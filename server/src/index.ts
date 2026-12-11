import {
  createSolanaRpc,
  isSignature,
  isSolanaError,
  SOLANA_ERROR__JSON_RPC__SERVER_ERROR_SEND_TRANSACTION_PREFLIGHT_FAILURE,
  SOLANA_ERROR__TRANSACTION_ERROR__BLOCKHASH_NOT_FOUND,
  type Base64EncodedWireTransaction,
} from "@solana/kit";
import { AiError, suggestClaims } from "./claims";
import { Gateway, LimitError, UpstreamError } from "./gateway";
import { searchTokens, tokenNumbers, tokenNumbersAt, tokenPrice } from "./tokens";
import { buildSeal, cosignSeal, loadFeePayer, MEMO_PROGRAM, SealError } from "./seal";

export { Gateway };

export interface Env {
  GATEWAY: DurableObjectNamespace<Gateway>;
  AI: Ai;
  RPC_URL: string;
  FEE_PAYER_KEY: string;
  COINGECKO_API_KEY: string;
  COINGECKO_PLAN: string; // "demo" or "paid"
  COINGECKO_CALLS_PER_DAY: string;
  SUGGESTIONS_PER_DAY: string; // for one caller
  SUGGESTIONS_PER_DAY_TOTAL: string;
}

const MINUTE = 60_000;
const DAY = 24 * 60 * MINUTE;
const REQUESTS_PER_MINUTE = 60;
const SEALS_PER_DAY = 30;
const SEALS_PER_DAY_TOTAL = 500;

/** Limits are counted per network address, stored only as a hash that changes every day. */
async function callerId(request: Request): Promise<string> {
  const day = Math.floor(Date.now() / DAY);
  const ip = request.headers.get("cf-connecting-ip") ?? "local";
  const hash = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(`${day}:${ip}`));
  return Array.from(new Uint8Array(hash).slice(0, 12), (b) => b.toString(16).padStart(2, "0")).join("");
}

/** 30 seconds of sound from the app is about 240 KB, or 320 KB as base64. */
const MAX_RECORDING_LENGTH = 700_000;

/** Whether [date] (YYYY-MM-DD) is today somewhere on Earth. */
const isToday = (date: string) =>
  /^\d{4}-\d{2}-\d{2}$/.test(date) && Math.abs(Date.parse(`${date}T12:00:00Z`) - Date.now()) <= 1.5 * DAY;

const json = (body: unknown, status = 200) => Response.json(body, { status });

async function readBody(request: Request, maxLength = 4096): Promise<Record<string, unknown>> {
  if (Number(request.headers.get("content-length")) > maxLength) throw new SealError("request is too large");
  const text = await request.text();
  if (text.length > maxLength) throw new SealError("request is too large");
  try {
    const body = JSON.parse(text);
    if (body && typeof body === "object") return body;
  } catch {
    // handled below
  }
  throw new SealError("request is not valid JSON");
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const { pathname, searchParams } = new URL(request.url);
    const rpc = createSolanaRpc(env.RPC_URL);
    try {
      if (!pathname.startsWith("/v1/")) return json({ error: "not found" }, 404);
      const gateway = env.GATEWAY.get(env.GATEWAY.idFromName("main"));
      const caller = await callerId(request);
      if (!(await gateway.take(`requests:${caller}`, REQUESTS_PER_MINUTE, MINUTE))) {
        throw new LimitError("Too many requests. Wait a minute and try again.");
      }

      if (request.method === "GET" && pathname === "/v1/tokens") {
        const query = (searchParams.get("q") ?? "").trim();
        if (query.length < 2 || query.length > 64) return json({ tokens: [] });
        return json({ tokens: await searchTokens(gateway, query) });
      }

      const token = pathname.match(/^\/v1\/tokens\/([A-Za-z0-9._-]{1,120})$/);
      if (request.method === "GET" && token && !/^\.+$/.test(token[1])) {
        const numbers = await tokenNumbers(gateway, token[1]);
        return numbers ? json(numbers) : json({ error: "CoinGecko has no price for this token" }, 404);
      }

      const latest = pathname.match(/^\/v1\/tokens\/([A-Za-z0-9._-]{1,120})\/price$/);
      if (request.method === "GET" && latest && !/^\.+$/.test(latest[1])) {
        const price = await tokenPrice(gateway, latest[1]);
        return price ? json(price) : json({ error: "CoinGecko has no price for this token" }, 404);
      }

      const past = pathname.match(/^\/v1\/tokens\/([A-Za-z0-9._-]{1,120})\/at\/(\d{13})$/);
      if (request.method === "GET" && past && !/^\.+$/.test(past[1])) {
        const time = Number(past[2]);
        if (time > Date.now()) return json({ error: "That date has not come yet" }, 400);
        const numbers = await tokenNumbersAt(gateway, past[1], time);
        return numbers ? json(numbers) : json({ error: "CoinGecko does not know this token" }, 404);
      }

      // The recording and the note are only passed to the AI: never stored or logged.
      if (request.method === "POST" && pathname === "/v1/claims") {
        const body = await readBody(request, MAX_RECORDING_LENGTH);
        const text = (value: unknown, max: number) => (typeof value === "string" ? value.slice(0, max) : "");
        const audio = text(body.audio, MAX_RECORDING_LENGTH);
        const note = text(body.text, 1_000);
        const today = text(body.today, 10);
        if (!(audio || note.trim()) || !/^[A-Za-z0-9+/]*=*$/.test(audio) || !isToday(today)) {
          throw new SealError("the recording could not be read");
        }
        if (
          !(await gateway.take(`suggestions:${caller}`, Number(env.SUGGESTIONS_PER_DAY), DAY)) ||
          !(await gateway.take("suggestions", Number(env.SUGGESTIONS_PER_DAY_TOTAL), DAY))
        ) {
          throw new LimitError("Today's free AI limit is reached. Please add your claims from the list.");
        }
        const token = { name: text(body.name, 60), symbol: text(body.symbol, 20) };
        return json(await suggestClaims(env.AI, { audio, text: note, today, ...token }));
      }

      if (request.method === "POST" && pathname === "/v1/seal/prepare") {
        const body = await readBody(request);
        const feePayer = await loadFeePayer(env.FEE_PAYER_KEY);
        const { value: lifetime } = await rpc.getLatestBlockhash({ commitment: "confirmed" }).send();
        const transaction = buildSeal(feePayer.address, String(body.owner), String(body.fingerprint), lifetime);
        return json({ transaction, feePayer: feePayer.address });
      }

      if (request.method === "POST" && pathname === "/v1/seal/submit") {
        const body = await readBody(request);
        const feePayer = await loadFeePayer(env.FEE_PAYER_KEY);
        const { wire } = await cosignSeal(feePayer, String(body.transaction));
        if (
          !(await gateway.take(`seals:${caller}`, SEALS_PER_DAY, DAY)) ||
          !(await gateway.take("seals", SEALS_PER_DAY_TOTAL, DAY))
        ) {
          throw new LimitError("Today's seal limit is reached. Try again tomorrow.");
        }
        const signature = await rpc
          .sendTransaction(wire as Base64EncodedWireTransaction, {
            encoding: "base64",
            preflightCommitment: "confirmed",
          })
          .send();
        return json({ signature });
      }

      const proof = pathname.match(/^\/v1\/seal\/([1-9A-HJ-NP-Za-km-z]{64,88})$/);
      if (request.method === "GET" && proof && isSignature(proof[1])) {
        const transaction = await rpc
          .getTransaction(proof[1], { commitment: "confirmed", encoding: "jsonParsed", maxSupportedTransactionVersion: 0 })
          .send();
        if (!transaction) return json({ status: "pending" });
        const { accountKeys, instructions } = transaction.transaction.message;
        const memo = instructions.find((i) => i.programId === MEMO_PROGRAM);
        return json({
          status: transaction.meta?.err ? "failed" : "confirmed",
          slot: Number(transaction.slot),
          blockTime: transaction.blockTime === null ? null : Number(transaction.blockTime),
          feePayer: accountKeys[0].pubkey,
          signers: accountKeys.filter((k) => k.signer).map((k) => k.pubkey),
          memo: memo && "parsed" in memo ? memo.parsed : null,
        });
      }

      return json({ error: "not found" }, 404);
    } catch (error) {
      if (error instanceof SealError) return json({ error: error.message }, 400);
      if (error instanceof LimitError) return json({ error: error.message }, 429);
      if (error instanceof AiError) {
        console.error("AI failed", error.message);
        return json({ error: "The AI can't help right now. Please add your claims from the list." }, 503);
      }
      if (error instanceof UpstreamError) return json({ error: "CoinGecko could not be reached" }, 502);
      if (
        isSolanaError(error, SOLANA_ERROR__JSON_RPC__SERVER_ERROR_SEND_TRANSACTION_PREFLIGHT_FAILURE) &&
        isSolanaError(error.cause, SOLANA_ERROR__TRANSACTION_ERROR__BLOCKHASH_NOT_FOUND)
      ) {
        return json({ error: "The approval took too long. Please seal again." }, 409);
      }
      // Names only: an RPC error message can contain the RPC URL.
      console.error("request failed", pathname, error instanceof Error ? `${error.name} ${(error as { context?: { __code?: number } }).context?.__code ?? ""}` : "unknown");
      return json({ error: "the Solana network could not be reached" }, 502);
    }
  },
};
