import { DurableObject } from "cloudflare:workers";
import type { Env } from "./index";

export class LimitError extends Error {}
export class UpstreamError extends Error {
  constructor(readonly status: number) {
    super(`CoinGecko answered ${status}`);
  }
}

const STALE_MS = 60 * 60 * 1000;
const UPSTREAM_PER_MINUTE = 30;

type Reply = { ok: true; body: string; fetchedAt: number } | { ok: false; limited: boolean; status: number };

/**
 * One instance for the whole app. It holds the CoinGecko cache and every usage limit, because the
 * CoinGecko key is shared with another project and the fee payer's SOL is limited.
 */
export class Gateway extends DurableObject<Env> {
  private readonly inFlight = new Map<string, Promise<Reply>>();

  constructor(ctx: DurableObjectState, env: Env) {
    super(ctx, env);
    ctx.storage.sql.exec(`
      CREATE TABLE IF NOT EXISTS cache (path TEXT PRIMARY KEY, body TEXT NOT NULL, fetched_at INTEGER NOT NULL, keep_until INTEGER NOT NULL);
      CREATE TABLE IF NOT EXISTS usage (name TEXT PRIMARY KEY, count INTEGER NOT NULL, ends_at INTEGER NOT NULL);
    `);
  }

  /** Counts one use of [name]. False once [limit] uses happened in the current window. */
  take(name: string, limit: number, windowMs: number): boolean {
    const now = Date.now();
    const sql = this.ctx.storage.sql;
    sql.exec("DELETE FROM usage WHERE ends_at <= ?", now);
    const endsAt = (Math.floor(now / windowMs) + 1) * windowMs;
    const { count } = sql
      .exec<{ count: number }>(
        `INSERT INTO usage VALUES (?, 1, ?) ON CONFLICT (name) DO UPDATE SET count = count + 1 RETURNING count`,
        `${name}:${windowMs}`,
        endsAt,
      )
      .one();
    return count <= limit;
  }

  /** A CoinGecko GET, cached for [ttlMs]. If CoinGecko fails, a copy up to an hour older may be used. */
  async coinGecko(path: string, ttlMs: number): Promise<Reply> {
    const now = Date.now();
    const [row] = this.ctx.storage.sql
      .exec<{ body: string; fetched_at: number }>("SELECT body, fetched_at FROM cache WHERE path = ?", path)
      .toArray();
    const cached: Reply | undefined = row && { ok: true, body: row.body, fetchedAt: row.fetched_at };
    if (row && now - row.fetched_at < ttlMs) return cached!;

    let request = this.inFlight.get(path);
    if (!request) {
      request = this.request(path, ttlMs).finally(() => this.inFlight.delete(path));
      this.inFlight.set(path, request);
    }
    const reply = await request;
    if (!reply.ok && reply.status !== 404 && row && now - row.fetched_at < ttlMs + STALE_MS) return cached!;
    return reply;
  }

  private async request(path: string, ttlMs: number): Promise<Reply> {
    const limit = Number(this.env.COINGECKO_CALLS_PER_DAY);
    if (!this.take("coingecko", UPSTREAM_PER_MINUTE, 60_000) || !this.take("coingecko", limit, 86_400_000)) {
      console.warn("CoinGecko budget used up");
      return { ok: false, limited: true, status: 429 };
    }
    const paid = this.env.COINGECKO_PLAN === "paid";
    const base = paid ? "https://pro-api.coingecko.com/api/v3" : "https://api.coingecko.com/api/v3";
    let response: Response;
    try {
      response = await fetch(base + path, {
        headers: {
          [paid ? "x-cg-pro-api-key" : "x-cg-demo-api-key"]: this.env.COINGECKO_API_KEY,
          accept: "application/json",
          "user-agent": "cloudflare-worker",
        },
        signal: AbortSignal.timeout(10_000),
      });
    } catch {
      return { ok: false, limited: false, status: 504 };
    }
    if (!response.ok) {
      await response.body?.cancel();
      console.warn("CoinGecko error", response.status);
      return { ok: false, limited: response.status === 429, status: response.status };
    }
    const body = await response.text();
    const now = Date.now();
    this.ctx.storage.sql.exec("DELETE FROM cache WHERE keep_until <= ?", now);
    this.ctx.storage.sql.exec("INSERT OR REPLACE INTO cache VALUES (?, ?, ?, ?)", path, body, now, now + ttlMs + STALE_MS);
    return { ok: true, body, fetchedAt: now };
  }
}
