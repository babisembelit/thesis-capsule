// Scores voice to claims on spoken notes. Needs macOS and a running `npm run dev`.
// The voices are the computer's own, so a good score here is not a score for real speech.
// Usage: node eval/run.mjs [notes-2.json] [--text]   (--text skips the speech step)
import { execFileSync } from "node:child_process";
import { mkdtempSync, readFileSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";

const notes = JSON.parse(readFileSync(new URL(process.argv.find((a) => a.endsWith(".json")) ?? "notes.json", import.meta.url), "utf8"));
const voices = (process.env.VOICES ?? "Samantha,Daniel,Karen,Moira,Rishi,Tessa").split(",");
const textOnly = process.argv.includes("--text");
const folder = mkdtempSync(join(tmpdir(), "notes-"));
const now = new Date();
const iso = (y, m, d) => new Date(Date.UTC(y, m, d)).toISOString().slice(0, 10);
const [Y, M, D] = [now.getFullYear(), now.getMonth(), now.getDate()];
const today = iso(Y, M, D);

function expectedDate(text) {
  if (!text || text === "any") return text;
  const plus = text.match(/^\+(\d+) (days|months)$/);
  if (plus) return plus[2] === "days" ? iso(Y, M, D + +plus[1]) : iso(Y, M + +plus[1], D);
  const weekday = ["sunday", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday"].indexOf(text);
  if (weekday >= 0) return iso(Y, M, D + ((weekday - now.getDay() + 6) % 7) + 1);
  return [`${Y}-${text}`, `${Y + 1}-${text}`].find((date) => date > today);
}

let right = 0;
for (const [i, [text, claims, date]] of notes.entries()) {
  const body = { name: "Jupiter", symbol: "JUP", today };
  if (textOnly) body.text = text;
  else {
    const file = join(folder, `${i}.m4a`);
    execFileSync("say", ["-v", voices[i % voices.length], "-o", file, "--file-format=m4af", "--data-format=aac@44100", text]);
    body.audio = readFileSync(file).toString("base64");
  }
  const started = Date.now();
  const response = await fetch("http://localhost:8787/v1/claims", { method: "POST", body: JSON.stringify(body) });
  const answer = await response.json();
  const got = (answer.claims ?? []).map((c) => [c.metric, c.rule, c.amount].filter((x) => x !== null).join(" "));
  const wanted = expectedDate(date);
  const ok = response.ok && [...got].sort().join() === [...claims].sort().join() && (wanted === "any" || wanted === answer.date);
  right += ok;
  console.log(`${ok ? "ok   " : "WRONG"} ${i + 1}. ${((Date.now() - started) / 1000).toFixed(1)} s  ${got.join(", ") || "no claims"} · ${answer.date} · skipped: ${JSON.stringify(answer.skipped)}`);
  if (!ok) console.log(`        wanted ${claims.join(", ") || "no claims"} · ${wanted}\n        heard  ${answer.transcript ?? JSON.stringify(answer)}`);
}
rmSync(folder, { recursive: true });
console.log(`${right} of ${notes.length} right`);
