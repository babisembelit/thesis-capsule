import { describe, expect, it } from "vitest";
import { readAnswer } from "../src/claims";

const NOTE = "I think the price doubles by the end of January. They are launching an app.";
const read = (claims: unknown[], deadline: unknown = { kind: "none" }, today = "2026-12-10") =>
  readAnswer({ claims, deadline }, NOTE, today);

describe("readAnswer", () => {
  it("keeps a good claim with the user's words", () => {
    expect(read([{ quote: "the price doubles", metric: "price", rule: "rises", amount: 100 }]).claims).toEqual([
      { metric: "price", rule: "rises", amount: 100, quote: "the price doubles" },
    ]);
  });

  it("drops the AI's amount when the rule has none", () => {
    expect(read([{ quote: "x", metric: "volume", rule: "up", amount: 12 }]).claims).toEqual([
      { metric: "volume", rule: "up", amount: null, quote: null },
    ]);
  });

  it("reads a dollar target", () => {
    expect(read([{ quote: "price", metric: "price", rule: "above_dollars", amount: 0.5 }]).claims).toEqual([
      { metric: "price", rule: "reaches", amount: 0.5, quote: "price" },
    ]);
  });

  it("skips what can't be checked, in the user's words", () => {
    const answer = read([
      { quote: "They are launching an app", metric: "other", rule: "other", amount: 0 },
      { quote: "words the user never said", metric: "other", rule: "other", amount: 0 },
      { quote: "price doubles", metric: "price", rule: "below_dollars", amount: 1 },
    ]);
    expect(answer).toEqual({ claims: [], skipped: ["They are launching an app", "price doubles"], date: null });
  });

  it("does not list part of a good claim as skipped", () => {
    const answer = read([
      { quote: "the price doubles by the end of January", metric: "price", rule: "rises", amount: 100 },
      { quote: "by the end of January", metric: "other", rule: "other", amount: 0 },
    ]);
    expect(answer.skipped).toEqual([]);
  });

  it.each([
    ["rises", 0], ["rises", -5], ["rises", "100"], ["rises", 1e9], ["falls", 150], ["above_dollars", 0], ["above_dollars", Infinity],
  ])("refuses %s %s", (rule, amount) => {
    expect(read([{ quote: "price", metric: "price", rule, amount }]).claims).toEqual([]);
  });

  it("lists the same claim once", () => {
    const claim = { quote: "price", metric: "price", rule: "up", amount: 0 };
    expect(read([claim, claim]).claims).toHaveLength(1);
  });

  it("prefers a claim with a number over the same one without", () => {
    const claims = read([
      { quote: "price", metric: "price", rule: "up", amount: 0 },
      { quote: "price", metric: "price", rule: "rises", amount: 80 },
      { quote: "price", metric: "volume", rule: "up", amount: 0 },
    ]).claims;
    expect(claims.map((c) => `${c.metric} ${c.rule}`)).toEqual(["price rises", "volume up"]);
  });

  it("survives nonsense", () => {
    for (const answer of [null, undefined, "hi", {}, { claims: "x", deadline: 3 }, { claims: [null, 1, "a"] }]) {
      expect(readAnswer(answer, NOTE, "2026-12-10")).toEqual({ claims: [], skipped: [], date: null });
    }
  });
});

describe("deadline", () => {
  it.each([
    [{ kind: "none" }, null],
    [{ kind: "after", count: 10, unit: "days" }, "2026-12-20"],
    [{ kind: "after", count: 3, unit: "weeks" }, "2026-12-31"],
    [{ kind: "after", count: 1, unit: "years" }, "2027-12-10"],
    [{ kind: "after", count: 5, unit: "years" }, null],
    [{ kind: "after", count: 2, unit: "hours" }, null],
    [{ kind: "date", month: 1, day: 31 }, "2027-01-31"],
    [{ kind: "date", month: 12, day: 31 }, "2026-12-31"],
    [{ kind: "date", month: 12, day: 10 }, "2027-12-10"],
    [{ kind: "date", month: 2, day: 31 }, "2027-02-28"],
    [{ kind: "date", month: 1, day: 5, year: 2026 }, null],
    [{ kind: "date", month: 13, day: 1 }, null],
    [{ kind: "weekday", weekday: "friday" }, "2026-12-11"], // 10 December 2026 is a Thursday.
    [{ kind: "weekday", weekday: "thursday" }, "2026-12-17"],
  ])("%j is %s", (deadline, date) => {
    expect(read([], deadline).date).toBe(date);
  });

  it("a month after 31 January is 28 February", () => {
    expect(read([], { kind: "after", count: 1, unit: "months" }, "2027-01-31").date).toBe("2027-02-28");
  });
});
