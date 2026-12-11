import { describe, expect, it } from "vitest";
import { readPrice, readCoin, readNumbers, readNumbersAt, readPoolUsd, readSearch, volume7d, type Point } from "../src/market";

const HOUR = 3_600_000;
const now = 1_796_909_600_000;
const hourly = (hours: number, value: (hoursAgo: number) => number | null): Point[] =>
  Array.from({ length: hours + 1 }, (_, i) => [now - (hours - i) * HOUR, value(hours - i)]);

describe("volume7d", () => {
  it("averages 7 points one day apart", () => {
    expect(volume7d(hourly(168, (h) => (h % 24 === 0 ? h / 24 + 1 : 999)), now)).toBe(4); // (1+…+7)/7
  });
  it("works with daily points that are up to 3 hours off", () => {
    const daily: Point[] = Array.from({ length: 8 }, (_, i) => [now - i * 24 * HOUR - 2 * HOUR, 10]);
    expect(volume7d(daily, now)).toBe(10);
  });
  it("gives no answer when a day is missing or zero", () => {
    expect(volume7d(hourly(100, () => 10), now)).toBeNull();
    expect(volume7d(hourly(168, (h) => (h > 40 && h < 60 ? 0 : 10)), now)).toBeNull();
  });
});

describe("reading CoinGecko", () => {
  it("uses the last price and treats a zero market cap as unknown", () => {
    const chart = { prices: hourly(168, (h) => 100 - h), market_caps: hourly(168, () => 0), total_volumes: hourly(168, () => 5) };
    expect(readNumbers(chart)).toEqual({ time: now, price: 100, marketCap: null, volume7d: 5 });
  });
  it("reads a past date without looking past it", () => {
    const points = [...hourly(168, () => 10), [now + HOUR / 2, 999] as Point];
    const chart = { prices: points, market_caps: [], total_volumes: points };
    expect(readNumbersAt(chart, null, now + 60_000)).toEqual({ time: now, price: 10, marketCap: null, volume7d: 10 });
    expect(readNumbersAt(chart, null, now + 10 * HOUR).price).toBeNull(); // the last point is too old
  });
  it("prefers 5-minute points when there are any", () => {
    const points = hourly(168, () => 10);
    const chart = { prices: points, market_caps: points, total_volumes: points };
    const fine: Point[] = [[now + 20 * 60_000, 12], [now + 25 * 60_000, 17], [now + 30 * 60_000, 99]];
    const recent = { prices: fine, market_caps: fine, total_volumes: fine };
    expect(readNumbersAt(chart, recent, now + 26 * 60_000)).toEqual({
      time: now + 25 * 60_000,
      price: 17,
      marketCap: 17,
      volume7d: 11, // (17 + 6 × 10) / 7
    });
  });
  it("has no numbers without a price", () => {
    expect(readNumbers({ prices: [], market_caps: [], total_volumes: [] })).toBeNull();
    expect(readNumbers({ prices: [[now, null]], market_caps: [], total_volumes: [] })).toBeNull();
  });
  it("reads pool size, coins and search results", () => {
    expect(readPoolUsd({ data: { attributes: { total_reserve_in_usd: "3145326.679" } } })).toBe(3145326.679);
    expect(readPoolUsd({ data: { attributes: { total_reserve_in_usd: "0.0" } } })).toBeNull();
    expect(readPoolUsd(null)).toBeNull();
    expect(readCoin({ id: "bitcoin", symbol: "btc", name: "Bitcoin", platforms: { "": "" } }).solanaAddress).toBeNull();
    expect(readSearch({ coins: [{ id: "a", symbol: "a", name: "A", market_cap_rank: null }] })).toEqual([
      { id: "a", symbol: "A", name: "A", image: null, rank: null },
    ]);
  });
});

describe("readPrice", () => {
  it("reads the price and when it is from", () => {
    expect(readPrice({ bonk: { usd: 0.00001, last_updated_at: 1796916310 } }, "bonk")).toEqual({ price: 0.00001, time: 1796916310000 });
  });

  it("has no answer for an unknown token or a missing price", () => {
    expect(readPrice({}, "bonk")).toBeNull();
    expect(readPrice({ bonk: { usd: null, last_updated_at: 1796916310 } }, "bonk")).toBeNull();
  });
});
