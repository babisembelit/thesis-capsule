/** Pure reading of CoinGecko responses. Missing data becomes null, never a guess. */

const HOUR = 3_600_000;
const DAY = 24 * HOUR;

export type Point = [time: number, value: number | null];
export interface Chart {
  prices: Point[];
  market_caps: Point[];
  total_volumes: Point[];
}

export interface TokenSummary {
  id: string;
  symbol: string;
  name: string;
  image: string | null;
  rank: number | null;
}

/** CoinGecko uses 0 for "unknown" market cap, volume and pool size. */
const positive = (value: unknown): number | null => {
  const n = typeof value === "string" ? Number(value) : value;
  return typeof n === "number" && Number.isFinite(n) && n > 0 ? n : null;
};

/** The closest point to [time], if one lies within [tolerance]. */
export function valueAt(points: Point[], time: number, tolerance: number): { time: number; value: number } | null {
  let best: { time: number; value: number } | null = null;
  for (const [t, v] of points) {
    const value = positive(v);
    if (value === null || Math.abs(t - time) > tolerance) continue;
    if (!best || Math.abs(t - time) < Math.abs(best.time - time)) best = { time: t, value };
  }
  return best;
}

/**
 * Average daily volume over the 7 days up to [time]. Each CoinGecko point already covers the
 * 24 hours before it, so 7 points one day apart cover exactly 7 days. All 7 must exist.
 */
export function volume7d(points: Point[], time: number): number | null {
  let total = 0;
  for (let day = 0; day < 7; day++) {
    const point = valueAt(points, time - day * DAY, 3 * HOUR);
    if (!point) return null;
    total += point.value;
  }
  return total / 7;
}

export function readSearch(body: any): TokenSummary[] {
  return (body?.coins ?? []).slice(0, 20).map((coin: any) => ({
    id: coin.id,
    symbol: String(coin.symbol ?? "").toUpperCase(),
    name: coin.name,
    image: coin.large ?? coin.thumb ?? null,
    rank: coin.market_cap_rank ?? null,
  }));
}

export function readCoin(body: any): TokenSummary & { solanaAddress: string | null } {
  return {
    id: body.id,
    symbol: String(body.symbol ?? "").toUpperCase(),
    name: body.name,
    image: body.image?.large ?? null,
    rank: body.market_cap_rank ?? null,
    solanaAddress: body.platforms?.solana || null,
  };
}

export function readNumbers(chart: Chart) {
  const last = chart.prices.at(-1);
  if (!last || positive(last[1]) === null) return null;
  const time = last[0];
  return {
    time,
    price: last[1] as number,
    marketCap: valueAt(chart.market_caps, time, HOUR)?.value ?? null,
    volume7d: volume7d(chart.total_volumes, time),
  };
}

/**
 * The numbers on a past date, for marking a claim. Price and market cap are the last known value
 * at or before [time], at most 3 hours old, so nothing after the due date can count.
 * CoinGecko's hourly [chart] covers the week before; [recent] adds its 5-minute points, which it
 * only has for the last day. The answer's `time` is when the price is really from.
 */
export function readNumbersAt(chart: Chart, recent: Chart | null, time: number) {
  const before = (name: keyof Chart) => [...chart[name], ...(recent?.[name] ?? [])].filter(([t]) => t <= time);
  const price = valueAt(before("prices"), time, 3 * HOUR);
  return {
    time: price?.time ?? null,
    price: price?.value ?? null,
    marketCap: valueAt(before("market_caps"), time, 3 * HOUR)?.value ?? null,
    volume7d: volume7d(before("total_volumes"), time),
  };
}

/** CoinGecko's simple price answer for one token, with the time the price is from. */
export function readPrice(body: any, id: string): { price: number; time: number } | null {
  const price = positive(body?.[id]?.usd);
  const time = positive(body?.[id]?.last_updated_at);
  return price === null || time === null ? null : { price, time: time * 1000 };
}

export const readPoolUsd = (body: any): number | null => positive(body?.data?.attributes?.total_reserve_in_usd);
