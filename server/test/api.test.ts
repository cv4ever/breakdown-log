import { afterAll, beforeAll, describe, expect, test } from "bun:test";
import { PGlite } from "@electric-sql/pglite";
import { PGLiteSocketServer } from "@electric-sql/pglite-socket";
import { SQL } from "bun";
import { mkdtemp, rm } from "node:fs/promises";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { type App, createApp, createInvite } from "../src/app";
import { migrate } from "../src/db";

let db: PGlite;
let socket: PGLiteSocketServer;
let sql: SQL;
let photoDir: string;
let app: App;

beforeAll(async () => {
	db = await PGlite.create();
	// Windows reserves random port ranges (EACCES); try a few until one binds.
	let port = 0;
	for (let attempt = 0; ; attempt++) {
		port = 20000 + Math.floor(Math.random() * 20000);
		socket = new PGLiteSocketServer({ db, port, host: "127.0.0.1" });
		try {
			await socket.start();
			break;
		} catch (err) {
			if (attempt >= 10) throw err;
		}
	}
	sql = new SQL({ url: `postgres://postgres@127.0.0.1:${port}/postgres`, max: 1 });
	await migrate(sql);
	photoDir = await mkdtemp(join(tmpdir(), "logbook-photos-"));
	app = createApp({ sql, photoDir, limits: { perDevicePerMinute: 1000, invitesPerIpPerHour: 5 } });
	await app.init();
}, 60_000);

afterAll(async () => {
	await sql.close();
	await socket.stop();
	await db.close();
	await rm(photoDir, { recursive: true, force: true });
});

function call(method: string, path: string, opts: { token?: string; body?: unknown; raw?: Uint8Array<ArrayBuffer>; ip?: string; app?: string } = {}) {
	const headers: Record<string, string> = {};
	if (opts.token) headers.authorization = `Bearer ${opts.token}`;
	if (opts.app) headers["x-app"] = opts.app;
	let body: BodyInit | undefined;
	if (opts.raw) body = opts.raw;
	else if (opts.body !== undefined) {
		headers["content-type"] = "application/json";
		body = JSON.stringify(opts.body);
	}
	return app.fetch(new Request(`http://test${path}`, { method, headers, body }), opts.ip ?? "1.1.1.1");
}

async function join_(name: string, admin = false) {
	const code = await createInvite(sql, name, admin, "test");
	const res = await call("POST", "/v1/devices", { body: { code: code.toLowerCase().replace(/(.{4})/, "$1-"), deviceName: "test phone" } });
	expect(res.status).toBe(200);
	return (await res.json()) as { token: string; name: string; admin: boolean };
}

const edit = (entryId: string, field: string, value: unknown, batchId = crypto.randomUUID()) => ({
	id: crypto.randomUUID(), entryId, batchId, field, value, editedAt: new Date().toISOString(),
});

describe("invites and devices", () => {
	test("a code works once, ignoring case and dashes", async () => {
		const code = await createInvite(sql, "Paulo", true, "test");
		const first = await call("POST", "/v1/devices", { body: { code: `${code.slice(0, 4)}-${code.slice(4).toLowerCase()}` } });
		expect(await first.json()).toMatchObject({ name: "Paulo", admin: true });
		const again = await call("POST", "/v1/devices", { body: { code } });
		expect(again.status).toBe(403);
	});

	test("calls without a valid token are refused", async () => {
		expect((await call("GET", "/v1/me")).status).toBe(401);
		expect((await call("GET", "/v1/me", { token: "nope" })).status).toBe(401);
	});

	test("an admin invites and revokes; a revoked device is locked out", async () => {
		const admin = await join_("Carlos", true);
		const invite = await call("POST", "/v1/invites", { token: admin.token, body: { name: "Mário" } });
		const { code } = (await invite.json()) as { code: string };
		const mario = (await (await call("POST", "/v1/devices", { body: { code } })).json()) as { token: string };
		expect(await (await call("GET", "/v1/me", { token: mario.token })).json()).toEqual({ name: "Mário", admin: false });
		expect((await call("POST", "/v1/invites", { token: mario.token, body: { name: "X" } })).status).toBe(403);

		const { devices } = (await (await call("GET", "/v1/devices", { token: admin.token })).json()) as { devices: { id: string; name: string }[] };
		const target = devices.find((d) => d.name === "Mário")!;
		expect((await call("DELETE", `/v1/devices/${target.id}`, { token: admin.token })).status).toBe(200);
		expect((await call("GET", "/v1/me", { token: mario.token })).status).toBe(401);
	});

	test("admins see each phone's app version", async () => {
		const admin = await join_("Carlos", true);
		await call("GET", "/v1/me", { token: admin.token, app: "0.4.1 (6) play" });
		await call("GET", "/v1/me", { token: admin.token });
		const { devices } = (await (await call("GET", "/v1/devices", { token: admin.token })).json()) as { devices: { self: boolean; app: string | null }[] };
		expect(devices.find((d) => d.self)?.app).toBe("0.4.1 (6) play");
	});

	test("invite guessing is rate limited per address", async () => {
		const statuses = [];
		for (let i = 0; i < 7; i++) statuses.push((await call("POST", "/v1/devices", { body: { code: "AAAAAAAA" }, ip: "9.9.9.9" })).status);
		expect(statuses.slice(0, 5)).toEqual([403, 403, 403, 403, 403]);
		expect(statuses.slice(5)).toEqual([429, 429]);
	});
});

describe("edits", () => {
	test("push is idempotent, pull pages in seq order, author comes from the token", async () => {
		const paulo = await join_("Paulo");
		const entry = crypto.randomUUID();
		const batch = crypto.randomUUID();
		const edits = [edit(entry, "sector", "forno", batch), edit(entry, "fault", "Queimador 3 sem chama", batch), edit(entry, "open", true, batch)];
		const first = (await (await call("POST", "/v1/edits", { token: paulo.token, body: { edits } })).json()) as { seqs: Record<string, number> };
		const again = (await (await call("POST", "/v1/edits", { token: paulo.token, body: { edits: [...edits, { ...edits[0], author: "Forged" }] } })).json()) as { seqs: Record<string, number> };
		expect(again.seqs).toEqual(first.seqs);

		const start = Math.min(...Object.values(first.seqs)) - 1;
		const page1 = (await (await call("GET", `/v1/edits?after=${start}&limit=2`, { token: paulo.token })).json()) as { edits: { seq: number; field: string; value: unknown; author: string }[]; last: number };
		expect(page1.edits.map((e) => e.field)).toEqual(["sector", "fault"]);
		const page2 = (await (await call("GET", `/v1/edits?after=${page1.last}`, { token: paulo.token })).json()) as typeof page1;
		expect(page2.edits.map((e) => [e.field, e.value, e.author])).toEqual([["open", true, "Paulo"]]);
	});

	test("bad edits are rejected whole", async () => {
		const paulo = await join_("Paulo");
		const entry = crypto.randomUUID();
		const res = await call("POST", "/v1/edits", { token: paulo.token, body: { edits: [edit(entry, "fault", "ok"), edit(entry, "drop table", 1)] } });
		expect(res.status).toBe(400);
		const after = (await (await call("GET", "/v1/edits?after=0", { token: paulo.token })).json()) as { edits: { entryId: string }[] };
		expect(after.edits.some((e) => e.entryId === entry)).toBe(false);
	});

	test("a field this server version does not know is stored and handed out", async () => {
		const paulo = await join_("Paulo");
		const entry = crypto.randomUUID();
		const res = await call("POST", "/v1/edits", { token: paulo.token, body: { edits: [edit(entry, "deleted", true), edit(entry, "partNumber", "6204-2RS")] } });
		expect(res.status).toBe(200);
		const pulled = (await (await call("GET", "/v1/edits?after=0", { token: paulo.token })).json()) as { edits: { entryId: string; field: string }[] };
		expect(pulled.edits.filter((e) => e.entryId === entry).map((e) => e.field)).toEqual(["deleted", "partNumber"]);
	});

	test("a phone whose last pulled edit is gone or renumbered is told to start again", async () => {
		const paulo = await join_("Paulo");
		const e = edit(crypto.randomUUID(), "fault", "x");
		const { seqs } = (await (await call("POST", "/v1/edits", { token: paulo.token, body: { edits: [e] } })).json()) as { seqs: Record<string, number> };
		const seq = seqs[e.id];
		const pull = async (after: number, check: string) => (await call("GET", `/v1/edits?after=${after}&check=${check}`, { token: paulo.token })).json();
		const ok = (await pull(seq, e.id)) as { reset?: boolean; last: number };
		expect([ok.reset, ok.last]).toEqual([undefined, seq]);
		expect(await pull(seq + 1, e.id)).toEqual({ reset: true, edits: [], last: 0 });
		expect(await pull(seq, crypto.randomUUID())).toEqual({ reset: true, edits: [], last: 0 });
	});

	test("an admin re-sending after a restore keeps each edit's author", async () => {
		const admin = await join_("Carlos", true);
		const mine = { ...edit(crypto.randomUUID(), "fault", "x"), author: "Mário" };
		const { seqs } = (await (await call("POST", "/v1/edits", { token: admin.token, body: { edits: [mine] } })).json()) as { seqs: Record<string, number> };
		const page = (await (await call("GET", `/v1/edits?after=${seqs[mine.id] - 1}`, { token: admin.token })).json()) as { edits: { author: string }[] };
		expect(page.edits[0].author).toBe("Mário");
	});

	test("phones older than the minimum version are told to update", async () => {
		const strict = createApp({ sql, photoDir, minAppCode: 7 });
		const paulo = await join_("Paulo");
		const me = (app?: string) => strict.fetch(new Request("http://test/v1/me", { headers: { authorization: `Bearer ${paulo.token}`, ...(app ? { "x-app": app } : {}) } }));
		expect((await me()).status).toBe(426);
		expect((await me("0.4.1 (6) play")).status).toBe(426);
		expect((await me("0.5.0 (7) play")).status).toBe(200);
	});
});

describe("photos", () => {
	test("JPEG upload is stored once and served back", async () => {
		const paulo = await join_("Paulo");
		const id = crypto.randomUUID();
		const jpeg = new Uint8Array([0xff, 0xd8, 0xff, 0xe0, 1, 2, 3]);
		expect((await call("PUT", `/v1/photos/${id}`, { token: paulo.token, raw: jpeg })).status).toBe(200);
		expect((await call("PUT", `/v1/photos/${id}`, { token: paulo.token, raw: jpeg })).status).toBe(200);
		const res = await call("GET", `/v1/photos/${id}`, { token: paulo.token });
		expect(new Uint8Array(await res.arrayBuffer())).toEqual(jpeg);
		expect((await call("PUT", `/v1/photos/${crypto.randomUUID()}`, { token: paulo.token, raw: new Uint8Array([1, 2]) })).status).toBe(415);
	});
});

describe("recordings", () => {
	test("M4A upload is served back, a recording edit carries its metadata, other bytes are refused", async () => {
		const paulo = await join_("Paulo");
		const id = crypto.randomUUID();
		const m4a = new Uint8Array([0, 0, 0, 0x18, ...new TextEncoder().encode("ftypM4A "), 1, 2, 3]);
		expect((await call("PUT", `/v1/audio/${id}`, { token: paulo.token, raw: m4a })).status).toBe(200);
		const res = await call("GET", `/v1/audio/${id}`, { token: paulo.token });
		expect(res.headers.get("content-type")).toBe("audio/mp4");
		expect(new Uint8Array(await res.arrayBuffer())).toEqual(m4a);
		expect((await call("PUT", `/v1/audio/${crypto.randomUUID()}`, { token: paulo.token, raw: new Uint8Array([0xff, 0xd8, 1, 2, 3, 4, 5, 6]) })).status).toBe(415);

		const entry = crypto.randomUUID();
		const recording = { id, seconds: 18, transcript: "Bom dia. A extrusora parou." };
		expect((await call("POST", "/v1/edits", { token: paulo.token, body: { edits: [edit(entry, "recording", recording)] } })).status).toBe(200);
		const pulled = (await (await call("GET", "/v1/edits?after=0", { token: paulo.token })).json()) as { edits: { entryId: string; value: unknown }[] };
		expect(pulled.edits.find((e) => e.entryId === entry)?.value).toEqual(recording);
	});
});
