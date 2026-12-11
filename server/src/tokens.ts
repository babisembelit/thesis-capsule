import { isAddress } from "@solana/kit";
import { LimitError, UpstreamError, type Gateway } from "./gateway";
import { readCoin, readNumbers, readNumbersAt, readPoolUsd, readPrice, readSearch, type TokenSummary } from "./market";

const MINUTE = 60_000;
const HOUR = 60 * MINUTE;
const DETAILS = "localization=false&tickers=false&market_data=false&community_data=false&developer_data=false";

type Market = DurableObjectStub<Gateway>;

async function get(market: Market, path: string, ttlMs: number): Promise<{ body: any; fetchedAt: number } | null> {
  const reply = await market.coinGecko(path, ttlMs);
  if (reply.ok) return { body: JSON.parse(reply.body), fetchedAt: reply.fetchedAt };
  if (reply.status === 404) return null;
  throw reply.limited ? new LimitError("CoinGecko's limit is used up for now. Try again later.") : new UpstreamError(reply.status);
}

/** Search by name or symbol, or look up one token by its Solana address. */
export async function searchTokens(market: Market, query: string): Promise<TokenSummary[]> {
  if (isAddress(query)) {
    const coin = await get(market, `/coins/solana/contract/${query}`, 24 * HOUR);
    if (!coin) return [];
    const { solanaAddress: _, ...summary } = readCoin(coin.body);
    return [summary];
  }
  const found = await get(market, `/search?query=${encodeURIComponent(query.toLowerCase())}`, 6 * HOUR);
  return found ? readSearch(found.body) : [];
}

/** Today's numbers for one token, or null if CoinGecko does not know it or has no price. */
export async function tokenNumbers(market: Market, id: string) {
  const [coin, chart] = await Promise.all([
    get(market, `/coins/${id}?${DETAILS}`, 7 * 24 * HOUR),
    get(market, `/coins/${id}/market_chart?vs_currency=usd&days=7`, 5 * MINUTE),
  ]);
  const numbers = chart && readNumbers(chart.body);
  if (!coin || !numbers) return null;

  const details = readCoin(coin.body);
  let poolUsd: number | null = null;
  let poolTime: number | null = null;
  if (details.solanaAddress) {
    // Pool size is an extra: without it the token still works, only that claim is not offered.
    const pool = await get(market, `/onchain/networks/solana/tokens/${details.solanaAddress}`, 5 * MINUTE).catch(() => null);
    poolUsd = pool && readPoolUsd(pool.body);
    poolTime = poolUsd === null ? null : pool!.fetchedAt;
  }
  return { ...details, ...numbers, poolUsd, poolTime };
}

/** Only the price, for the home-screen widget: one CoinGecko call instead of three. */
export async function tokenPrice(market: Market, id: string) {
  const reply = await get(market, `/simple/price?ids=${id}&vs_currencies=usd&include_last_updated_at=true&precision=full`, 15 * MINUTE);
  return reply && readPrice(reply.body, id);
}

/** The numbers on a past date. Every value can be null when CoinGecko has none for that date. */
export async function tokenNumbersAt(market: Market, id: string, time: number) {
  const from = Math.floor(time / 1000) - 7 * 24 * 3600;
  const to = Math.floor(time / 1000);
  const age = Date.now() - time;
  // CoinGecko may correct values for two days, so keep the answer only briefly until then.
  const ttl = age > 72 * HOUR ? 30 * 24 * HOUR : 5 * MINUTE;
  const [chart, recent] = await Promise.all([
    get(market, `/coins/${id}/market_chart/range?vs_currency=usd&from=${from}&to=${to}`, ttl),
    age < 23 * HOUR ? get(market, `/coins/${id}/market_chart?vs_currency=usd&days=1`, 5 * MINUTE) : null,
  ]);
  return chart && readNumbersAt(chart.body, recent?.body ?? null, time);
}
