// Scores recordings made through the app (milestone 2) from its logcat lines.
// Usage: bun spike/scripts/score-app.ts <dir with <clip>.log files> spike/testdata/pc-reference.json spike/testdata/cases.json
// Each log holds "transcript: …", "stop to form N ms (text M ms, backend): <reply>" and "peak PSS N MB".
import { readdirSync, readFileSync } from "node:fs";
import { join } from "node:path";

const [dir, referencePath, casesPath] = process.argv.slice(2);
const reference: Record<string, { text: string }> = JSON.parse(readFileSync(referencePath, "utf8"));
const cases: { id: string; truth: Record<string, unknown> }[] = JSON.parse(readFileSync(casesPath, "utf8"));
const words = (s: string) => s.toLowerCase().normalize("NFC").replace(/[^\p{L}\p{N}\s]/gu, " ").split(/\s+/).filter(Boolean);
function edits(h: string[], r: string[]) {
	const d = Array.from({ length: r.length + 1 }, (_, i) => [i, ...Array(h.length).fill(0)]);
	for (let j = 1; j <= h.length; j++) d[0][j] = j;
	for (let i = 1; i <= r.length; i++)
		for (let j = 1; j <= h.length; j++)
			d[i][j] = Math.min(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + (r[i - 1] === h[j - 1] ? 0 : 1));
	return d[r.length][h.length];
}

let errs = 0, total = 0;
const hits: Record<string, number> = { sector: 0, type: 0, downtime_min: 0, machine: 0 };
let scored = 0;
const times: number[] = [], pss: number[] = [];
for (const f of readdirSync(dir).filter((f) => f.endsWith(".log")).sort()) {
	const id = f.replace(".log", "");
	const log = readFileSync(join(dir, f), "utf8");
	const transcript = log.match(/transcript: (.*)/)?.[1] ?? "";
	const stop = log.match(/stop to form (\d+) ms \(text (\d+) ms, (\w+)\): (.*)/);
	const peak = Number(log.match(/peak PSS (\d+) MB/)?.[1] ?? 0);
	if (!stop) { console.log(`${id}: no result`); continue; }
	times.push(Number(stop[1])); pss.push(peak);
	const ref = reference[`${id}.wav`]?.text;
	let wer = "";
	if (ref && transcript) {
		const e = edits(words(transcript), words(ref)); errs += e; total += words(ref).length;
		wer = ` WER ${(100 * e / words(ref).length).toFixed(1)}%`;
	}
	const json = stop[4].match(/\{.*\}/)?.[0];
	const out = json ? JSON.parse(json) : null;
	console.log(`${id}: ${stop[1]} ms (text ${stop[2]} ms, ${stop[3]}), peak ${peak} MB${wer}`);
	const truth = cases.find((c) => c.id === id)?.truth;
	if (!truth) { console.log(`  no ground truth; reply ${JSON.stringify(out)}`); continue; }
	scored++;
	for (const k of ["sector", "type", "downtime_min"]) {
		// The app reads "45" and 45 alike (FormFill.parse), so the score does too.
		const got = k === "downtime_min" && out?.[k] != null ? Number(out[k]) : out?.[k];
		const ok = got === truth[k];
		if (ok) hits[k]++;
		console.log(`  ${ok ? "ok " : "BAD"} ${k}: ${JSON.stringify(out?.[k])} (truth ${JSON.stringify(truth[k])})`);
	}
	if (out?.machine) hits.machine++;
	for (const k of ["machine", "event", "fault", "fix", "time", "day"]) console.log(`  ... ${k}: ${JSON.stringify(out?.[k])} | truth ${JSON.stringify(truth[k] ?? null)}`);
}
times.sort((a, b) => a - b);
console.log(`\nWER vs PC reference: ${(100 * errs / total).toFixed(1)}% (${errs}/${total})`);
for (const k of Object.keys(hits)) console.log(`${k}: ${hits[k]}/${scored}${k === "machine" ? " filled" : ""}`);
console.log(`stop to form: median ${times[Math.floor(times.length / 2)]} ms, max ${times.at(-1)} ms; peak PSS max ${Math.max(...pss)} MB`);
