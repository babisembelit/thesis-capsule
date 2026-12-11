/**
 * Turns a spoken or written reason into suggested claims. The AI only fills in a form; this file
 * checks every answer and works out dates. The user approves each claim, and AI never marks one.
 */

const SPEECH_MODEL = "@cf/openai/whisper-large-v3-turbo";
const CLAIMS_MODEL = "@cf/meta/llama-3.3-70b-instruct-fp8-fast";

const METRICS = ["price", "market_cap", "volume", "pool"] as const;
const RULES = ["up", "down", "rises", "falls", "reaches"] as const;
/** The AI's names for the rules. "below_dollars" is there only so that it isn't mistaken for another rule. */
const AI_RULES = ["up", "down", "rises", "falls", "above_dollars", "below_dollars", "other"];
const WEEKDAYS = ["sunday", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday"];

export interface SuggestedClaim {
  metric: (typeof METRICS)[number];
  rule: (typeof RULES)[number];
  /** A percentage for "rises" and "falls", US dollars for "reaches", otherwise null. */
  amount: number | null;
  /** The user's own words behind this claim. */
  quote: string | null;
}

export interface Suggestions {
  transcript: string;
  claims: SuggestedClaim[];
  /** Parts of the reason that CoinGecko's numbers can't check, in the user's own words. */
  skipped: string[];
  /** The day the user named, as YYYY-MM-DD in their time zone. */
  date: string | null;
}

/** Workers AI failed or has used up its free units for today. */
export class AiError extends Error {}

const SCHEMA = {
  type: "object",
  properties: {
    claims: {
      type: "array",
      items: {
        type: "object",
        properties: {
          quote: { type: "string" },
          metric: { type: "string", enum: [...METRICS, "other"] },
          rule: { type: "string", enum: AI_RULES },
          amount: { type: "number" },
        },
        required: ["quote", "metric", "rule", "amount"],
      },
    },
    deadline: {
      type: "object",
      properties: {
        kind: { type: "string", enum: ["none", "after", "date", "weekday"] },
        count: { type: "number" },
        unit: { type: "string", enum: ["none", "hours", "days", "weeks", "months", "years"] },
        month: { type: "number" },
        day: { type: "number" },
        year: { type: "number" },
        weekday: { type: "string", enum: ["none", ...WEEKDAYS] },
      },
      required: ["kind", "count", "unit", "month", "day", "year", "weekday"],
    },
  },
  required: ["claims", "deadline"],
};

const INSTRUCTIONS = `You read a person's reason for buying a crypto token and list the predictions they make about the token's numbers. Answer in JSON only.

Each prediction has:
- quote: the exact words from the note that make the prediction.
- metric: "price", "market_cap", "volume" (trading volume), "pool" (liquidity or pool size). Use "other" for anything else, such as users, news, launches, holders, revenue, rank, or a comparison with another token.
- rule:
  "up" = goes up or grows, with no number given
  "down" = goes down or shrinks, with no number given
  "rises" = rises by a percentage, also "at least" or "more than" a percentage. amount is the percentage of increase: doubles = 100, triples = 200, 10x = 900, up by half = 50.
  "falls" = falls by a percentage, also "at least" a percentage. amount is the percentage of decrease: halves = 50.
  "above_dollars" = reaches, hits, passes or is above a price or size in US dollars, never a percentage. amount is the full number: "two billion" = 2000000000, "fifty cents" = 0.5.
  "below_dollars" = drops to or is below a price or size in US dollars.
  "other" = anything else.
- amount: the number for the rule, or 0 when the rule has none.

If the person talks about the token itself rising or falling ("it doubles", "it will pump"), the metric is "price".
Hopes and expectations count as predictions ("I want to see", "I'm betting on", "should"), and so do short phrases without a verb ("volume down a third"). When one sentence names several metrics ("price and volume both fall"), list one prediction for each metric. A phrase that only adds a number ("Volume recovers. Up at least 60%.") belongs to the prediction before it: list them as one, with the number.
List only what the person predicts will happen. Do not list what is already true, what they feel, reasons without a prediction, a time on its own, or plans and conditions ("if it drops, I sell"). Never invent a number. If a guess is corrected ("no wait, I mean 50"), use only the correction. If there is no prediction, claims is an empty list.

deadline is when the predictions should be true. Ignore times that belong to something else, such as a launch, a listing or the past:
- "after": count and unit, as in "in three weeks", "within a month" or "next month" (1 month). Use whole numbers: half a year = 6 months.
- "date": month and day as numbers, and year only if they said it. "End of January" = month 1, day 31. "By February" = month 2, day 1. "End of the year" = month 12, day 31.
- "weekday": weekday, as in "by Tuesday".
- "none": they named no time for the predictions.
Fill the fields that don't apply with 0 or "none".

Example note: "Volume down a third, price and liquidity both climb in ten days. They got a new partner in May."
Example answer: {"claims":[{"quote":"Volume down a third","metric":"volume","rule":"falls","amount":33},{"quote":"price and liquidity both climb","metric":"price","rule":"up","amount":0},{"quote":"price and liquidity both climb","metric":"pool","rule":"up","amount":0}],"deadline":{"kind":"after","count":10,"unit":"days","month":0,"day":0,"year":0,"weekday":"none"}}`;

export async function suggestClaims(
  ai: Ai,
  input: { audio?: string; text?: string; name: string; symbol: string; today: string },
): Promise<Suggestions> {
  const transcript = (input.audio ? await transcribe(ai, input.audio, input) : (input.text ?? "")).trim().slice(0, 2_000);
  if (!/\p{L}/u.test(transcript)) return { transcript: "", claims: [], skipped: [], date: null };
  let answer: unknown;
  try {
    const result = (await ai.run(CLAIMS_MODEL, {
      messages: [
        { role: "system", content: INSTRUCTIONS },
        { role: "user", content: `Token: ${input.name} (${input.symbol})\nNote: ${transcript}` },
      ],
      response_format: { type: "json_schema", json_schema: SCHEMA },
      temperature: 0,
      max_tokens: 700,
    } as never)) as { response?: unknown };
    answer = typeof result.response === "string" ? JSON.parse(result.response) : result.response;
  } catch (error) {
    throw new AiError(describe(error));
  }
  return { transcript, ...readAnswer(answer, transcript, input.today) };
}

async function transcribe(ai: Ai, audio: string, token: { name: string; symbol: string }): Promise<string> {
  try {
    const result = await ai.run(SPEECH_MODEL, {
      audio,
      language: "en",
      vad_filter: true,
      initial_prompt: `Why I am buying ${token.name} (${token.symbol}): price, market cap, trading volume, liquidity pool.`,
    });
    return result.text ?? "";
  } catch (error) {
    throw new AiError(describe(error));
  }
}

/** Never includes what the user said. */
const describe = (error: unknown) => (error instanceof SyntaxError ? "answer was not JSON" : error instanceof Error ? error.name : "unknown");

/** Keeps only what is well formed and can be marked. Exported for tests. */
export function readAnswer(answer: unknown, transcript: string, today: string): Omit<Suggestions, "transcript"> {
  const { claims: raw, deadline } = (answer ?? {}) as { claims?: unknown; deadline?: unknown };
  const claims: SuggestedClaim[] = [];
  const skipped: string[] = [];
  for (const item of Array.isArray(raw) ? raw.slice(0, 10) : []) {
    const quote = readQuote(item?.quote, transcript);
    const claim = readClaim(item, quote);
    if (!claim) {
      if (quote && !skipped.includes(quote)) skipped.push(quote);
    } else if (!claims.some((c) => c.metric === claim.metric && c.rule === claim.rule && c.amount === claim.amount)) {
      claims.push(claim);
    }
  }
  // "It drops, at least 15%" is one prediction: the one with the number says it all.
  const stronger = { up: "rises", down: "falls" } as Record<string, string>;
  const distinct = claims.filter((c) => !claims.some((o) => o.metric === c.metric && o.rule === stronger[c.rule]));
  // Part of a claim that was understood, such as its date, was not skipped.
  const missed = skipped.filter((quote) => !claims.some((c) => c.quote?.toLowerCase().includes(quote.toLowerCase())));
  return { claims: distinct.slice(0, 5), skipped: missed.slice(0, 3), date: readDeadline(deadline, today) };
}

function readClaim(item: Record<string, unknown> | null, quote: string | null): SuggestedClaim | null {
  const metric = METRICS.find((m) => m === item?.metric);
  const rule = item?.rule === "above_dollars" ? "reaches" : RULES.find((r) => r === item?.rule && r !== "reaches");
  if (!metric || !rule) return null;
  if (rule === "up" || rule === "down") return { metric, rule, amount: null, quote };
  const amount = item?.amount;
  if (typeof amount !== "number" || !Number.isFinite(amount) || amount <= 0) return null;
  if (rule === "falls" && amount > 100) return null;
  if (rule === "rises" && amount > 100_000) return null;
  return { metric, rule, amount, quote };
}

/** A quote counts only if the words really are in the note. */
function readQuote(quote: unknown, transcript: string): string | null {
  if (typeof quote !== "string") return null;
  const words = (text: string) => ` ${text.toLowerCase().replace(/[^\p{L}\p{N}.%$]+/gu, " ").replace(/\.(?=\s|$)/g, "").trim()} `;
  return words(quote).trim() && words(transcript).includes(words(quote)) ? quote.trim().slice(0, 200) : null;
}

/** The day the user named, if it is after [today] (YYYY-MM-DD) and at most a year ahead. */
function readDeadline(value: unknown, today: string): string | null {
  const d = (value ?? {}) as Record<string, unknown>;
  const start = new Date(`${today}T00:00:00Z`);
  const [year, month, day] = [start.getUTCFullYear(), start.getUTCMonth(), start.getUTCDate()];
  const isCount = (n: unknown): n is number => typeof n === "number" && Number.isInteger(n) && n > 0 && n < 1_000;
  let date: Date | null = null;
  if (d.kind === "after" && isCount(d.count)) {
    if (d.unit === "days") date = utc(year, month, day + d.count);
    if (d.unit === "weeks") date = utc(year, month, day + 7 * d.count);
    if (d.unit === "months") date = monthDay(year, month + d.count, day);
    if (d.unit === "years") date = monthDay(year + d.count, month, day);
  } else if (d.kind === "date" && isCount(d.month) && d.month <= 12 && isCount(d.day) && d.day <= 31) {
    const named = typeof d.year === "number" && d.year > 2000 ? Math.trunc(d.year) : null;
    date = monthDay(named ?? year, d.month - 1, d.day);
    if (named === null && date <= start) date = monthDay(year + 1, d.month - 1, d.day);
  } else if (d.kind === "weekday" && WEEKDAYS.includes(String(d.weekday))) {
    date = utc(year, month, day + ((WEEKDAYS.indexOf(String(d.weekday)) - start.getUTCDay() + 6) % 7) + 1);
  }
  if (!date || date <= start || date > monthDay(year + 1, month, day)) return null;
  return date.toISOString().slice(0, 10);
}

const utc = (year: number, month: number, day: number) => new Date(Date.UTC(year, month, day));

/** 31 February becomes the last day of February. */
const monthDay = (year: number, month: number, day: number) =>
  utc(year, month, Math.min(day, utc(year, month + 1, 0).getUTCDate()));
