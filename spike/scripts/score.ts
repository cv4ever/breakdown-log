// Scores a spike run: word error rate of the phone transcript against the PC
// Parakeet reference, and exact-match accuracy of the closed fields.
// Usage: bun scripts/score.ts <results-<backend>.json> <pc-reference.json> <cases.json>
// Free-text fields (machine, event, fault, fix) are printed side by side for review.
import { readFileSync } from "node:fs";

const [resultsPath, referencePath, casesPath] = process.argv.slice(2);
const results = JSON.parse(readFileSync(resultsPath, "utf8"));
const reference: Record<string, { text: string }> = JSON.parse(readFileSync(referencePath, "utf8"));
const cases: { id: string; truth: Record<string, unknown> }[] = JSON.parse(readFileSync(casesPath, "utf8"));

const words = (s: string) =>
	s.toLowerCase().normalize("NFC").replace(/[^\p{L}\p{N}\s]/gu, " ").split(/\s+/).filter(Boolean);

function wer(hyp: string, ref: string) {
	const h = words(hyp), r = words(ref);
	const d = Array.from({ length: r.length + 1 }, (_, i) => [i, ...Array(h.length).fill(0)]);
	for (let j = 1; j <= h.length; j++) d[0][j] = j;
	for (let i = 1; i <= r.length; i++)
		for (let j = 1; j <= h.length; j++)
			d[i][j] = Math.min(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + (r[i - 1] === h[j - 1] ? 0 : 1));
	return { errors: d[r.length][h.length], words: r.length };
}

function parse(raw: string): Record<string, unknown> | null {
	const m = raw.match(/\{[\s\S]*\}/);
	try { return m ? JSON.parse(m[0]) : null; } catch { return null; }
}

let errors = 0, total = 0;
const closed = ["sector", "type", "downtime_min"] as const;
const hits: Record<string, number> = { sector: 0, type: 0, downtime_min: 0 };
let scored = 0, invalid = 0;
const times: number[] = [];
for (const clip of results.clips) {
	const ref = reference[`${clip.id}.wav`]?.text;
	if (ref) {
		const w = wer(clip.transcript, ref);
		errors += w.errors; total += w.words;
		console.log(`${clip.id} WER ${(100 * w.errors / w.words).toFixed(1)}% (${w.errors}/${w.words})`);
	}
	times.push(clip.stop_to_form_ms);
	const out = parse(clip.llm_raw);
	if (!out) invalid++;
	const truth = cases.find((c) => c.id === clip.id)?.truth;
	if (!truth) { console.log(`  no ground truth; model said ${JSON.stringify(out)}`); continue; }
	scored++;
	for (const k of closed) {
		const ok = out != null && out[k] === truth[k];
		if (ok) hits[k]++;
		console.log(`  ${ok ? "ok " : "BAD"} ${k}: ${JSON.stringify(out?.[k])} (truth ${JSON.stringify(truth[k])})`);
	}
	for (const k of ["machine", "event", "fault", "fix"])
		console.log(`  ... ${k}: ${JSON.stringify(out?.[k])} | truth ${JSON.stringify(truth[k])}`);
}
times.sort((a, b) => a - b);
console.log(`\nWER vs PC reference: ${(100 * errors / total).toFixed(1)}% (${errors}/${total} words)`);
for (const k of closed) console.log(`${k}: ${hits[k]}/${scored}`);
console.log(`invalid JSON: ${invalid}/${results.clips.length}`);
console.log(`stop to form ms: median ${times[Math.floor(times.length / 2)]}, max ${times.at(-1)}`);
console.log(`loads ms: asr ${results.asr_load_ms}, llm ${results.llm_load_ms}; peak RSS ${results.peak_rss_mb} MB, VmHWM ${results.vm_hwm_mb} MB`);
