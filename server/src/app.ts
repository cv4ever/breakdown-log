import type { SQL } from "bun";
import { mkdir, rename, stat } from "node:fs/promises";
import { join } from "node:path";

/** Any short camelCase name is stored, so a new app field never blocks a phone's sync; phones ignore fields they don't know. */
const PLAIN_FIELD = /^[a-z][A-Za-z0-9]{0,39}$/;
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const PHOTO_FIELD = /^photo:([0-9a-f-]{36})$/i;
const CODE_ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ";
const INVITE_DAYS = 7;
const MAX_EDITS = 1000;
const MAX_VALUE_CHARS = 10_000;
/** Files kept next to entries: photos from the camera and voice recordings (AAC in MP4). */
const FILE_KINDS = {
	photos: { ext: "jpg", type: "image/jpeg", maxBytes: 10 * 1024 * 1024, label: "JPEG", valid: (b: Uint8Array) => b[0] === 0xff && b[1] === 0xd8 },
	audio: { ext: "m4a", type: "audio/mp4", maxBytes: 20 * 1024 * 1024, label: "M4A", valid: (b: Uint8Array) => new TextDecoder().decode(b.subarray(4, 8)) === "ftyp" },
} as const;
type FileKind = keyof typeof FILE_KINDS;

export type Limits = { perDevicePerMinute: number; invitesPerIpPerHour: number };
type Device = { id: string; name: string; admin: boolean };

const json = (body: unknown, status = 200) => Response.json(body, { status });
const fail = (status: number, error: string) => json({ error }, status);

export const sha256 = (s: string) => new Bun.CryptoHasher("sha256").update(s).digest("hex");
export const normalizeCode = (code: string) => code.toUpperCase().replace(/[^0-9A-Z]/g, "");

export function newCode() {
	const bytes = crypto.getRandomValues(new Uint8Array(8));
	return Array.from(bytes, (b) => CODE_ALPHABET[b % CODE_ALPHABET.length]).join("");
}

/** Fixed-window counters; one process, so memory is enough. */
class RateLimiter {
	private windows = new Map<string, { start: number; count: number }>();
	private current(key: string, windowMs: number) {
		const now = Date.now();
		let w = this.windows.get(key);
		if (!w || now - w.start >= windowMs) {
			if (this.windows.size > 10_000) this.prune(now, windowMs);
			w = { start: now, count: 0 };
			this.windows.set(key, w);
		}
		return w;
	}
	/** Counts a request; false once the window holds more than `limit`. */
	hit(key: string, limit: number, windowMs: number) {
		return ++this.current(key, windowMs).count <= limit;
	}
	exhausted(key: string, limit: number, windowMs: number) {
		return this.current(key, windowMs).count >= limit;
	}
	private prune(now: number, windowMs: number) {
		for (const [k, w] of this.windows) if (now - w.start >= windowMs) this.windows.delete(k);
	}
}

export async function createInvite(sql: SQL, name: string, admin: boolean, createdBy: string) {
	const code = newCode();
	await sql`insert into invites (code_hash, name, admin, created_by, expires_at)
		values (${sha256(code)}, ${name}, ${admin}, ${createdBy}, now() + make_interval(days => ${INVITE_DAYS}))`;
	return code;
}

type EditIn = { id: string; entryId: string; batchId: string; field: string; value: unknown; editedAt: string; author?: unknown };
type EditRow = { seq: string; id: string; entry_id: string; batch_id: string; field: string; value_json: string; author: string; edited_at: Date };
type DeviceRow = { id: string; name: string; admin: boolean; device_name: string; app: string | null; created_at: Date; last_seen_at: Date | null; revoked_at: Date | null };

/** Returns the edit typed, or why it is rejected. */
function parseEdit(e: unknown): EditIn | string {
	if (!e || typeof e !== "object") return "edit is not an object";
	const r = e as Record<string, unknown>;
	for (const k of ["id", "entryId", "batchId"]) {
		const v = r[k];
		if (typeof v !== "string" || !UUID.test(v)) return `bad ${k}`;
	}
	if (typeof r.field !== "string" || !(PLAIN_FIELD.test(r.field) || PHOTO_FIELD.test(r.field))) return `bad field ${String(r.field)}`;
	if (typeof r.editedAt !== "string" || Number.isNaN(Date.parse(r.editedAt))) return "bad editedAt";
	if (!("value" in r)) return "missing value";
	if (JSON.stringify(r.value).length > MAX_VALUE_CHARS) return "value too long";
	return r as EditIn; // every key checked above
}

export type App = { init(): Promise<void>; fetch(req: Request, ip?: string): Promise<Response> };

export function createApp(opts: { sql: SQL; photoDir: string; limits?: Limits; minAppCode?: number }): App {
	const { sql, photoDir } = opts;
	const limits = opts.limits ?? { perDevicePerMinute: 60, invitesPerIpPerHour: 10 };
	const limiter = new RateLimiter();

	async function authenticate(req: Request): Promise<Device | Response> {
		const token = req.headers.get("authorization")?.match(/^Bearer (\S+)$/)?.[1];
		if (!token) return fail(401, "missing token");
		// The app sends its version and where it was installed from, e.g. "0.4.1 (6) play", for the people list.
		const app = req.headers.get("x-app")?.slice(0, 60) ?? null;
		const [device] = await sql`update devices set last_seen_at = now(), app = coalesce(${app}, app)
			where token_hash = ${sha256(token)} and revoked_at is null
			returning id, name, admin`;
		if (!device) return fail(401, "unknown or revoked device");
		if (!limiter.hit(`device:${device.id}`, limits.perDevicePerMinute, 60_000)) return fail(429, "too many requests");
		// Set when a release changes sync in a way older phones would get wrong; they are told to update instead.
		const minAppCode = opts.minAppCode ?? 0;
		if (minAppCode > 0 && Number(app?.match(/\((\d+)\)/)?.[1] ?? 0) < minAppCode) return fail(426, "app update required");
		return device as Device;
	}

	async function claimInvite(req: Request, ip: string) {
		// Only failed claims count, so a crew joining from one factory address is not blocked.
		const key = `invite:${ip}`;
		if (limiter.exhausted(key, limits.invitesPerIpPerHour, 3_600_000)) return fail(429, "too many attempts");
		const body = await req.json().catch(() => null);
		if (typeof body?.code !== "string") return fail(400, "code required");
		const deviceName = typeof body.deviceName === "string" ? body.deviceName.slice(0, 100) : "";
		const token = Buffer.from(crypto.getRandomValues(new Uint8Array(32))).toString("base64url");
		const result = await sql.begin(async (tx) => {
			const [invite] = await tx`update invites set used_at = now()
				where code_hash = ${sha256(normalizeCode(body.code))} and used_at is null and expires_at > now()
				returning name, admin`;
			if (!invite) return null;
			await tx`insert into devices (token_hash, name, admin, device_name)
				values (${sha256(token)}, ${invite.name}, ${invite.admin}, ${deviceName})`;
			return invite;
		});
		if (!result) {
			limiter.hit(key, limits.invitesPerIpPerHour, 3_600_000);
			return fail(403, "invalid or used code");
		}
		return json({ token, name: result.name, admin: result.admin });
	}

	async function pushEdits(req: Request, device: Device) {
		const body = await req.json().catch(() => null);
		const raw = body?.edits;
		if (!Array.isArray(raw) || raw.length > MAX_EDITS) return fail(400, `edits must be an array of at most ${MAX_EDITS}`);
		const edits: EditIn[] = [];
		for (const e of raw) {
			const parsed = parseEdit(e);
			if (typeof parsed === "string") return fail(400, parsed);
			edits.push(parsed);
		}
		if (!edits.length) return json({ seqs: {} });
		const seqs: Record<string, number> = {};
		await sql.begin(async (tx) => {
			// One writer at a time, so seq order is commit order and a pull never skips a late commit.
			await tx`select pg_advisory_xact_lock(7140301)`;
			for (const e of edits) {
				// After a restore from backup, admin phones send back everyone's edits; those keep their author.
				// Anyone else's edits are always theirs.
				const author = device.admin && typeof e.author === "string" && e.author.trim() ? e.author.trim().slice(0, 60) : device.name;
				await tx`insert into edits (id, entry_id, batch_id, field, value_json, author, edited_at, device_id)
					values (${e.id}, ${e.entryId}, ${e.batchId}, ${e.field}, ${JSON.stringify(e.value ?? null)},
						${author}, ${e.editedAt}, ${device.id})
					on conflict (id) do nothing`;
			}
			const rows: { id: string; seq: string }[] = await tx`select id, seq from edits where id in ${tx(edits.map((e) => e.id))}`;
			for (const r of rows) seqs[r.id] = Number(r.seq);
		});
		return json({ seqs });
	}

	async function pullEdits(url: URL) {
		const after = Number(url.searchParams.get("after") ?? 0);
		const limit = Math.min(Number(url.searchParams.get("limit") ?? MAX_EDITS) || MAX_EDITS, MAX_EDITS);
		if (!Number.isSafeInteger(after) || after < 0) return fail(400, "bad after");
		// The phone names the edit it last pulled. If that edit is gone or renumbered, the server was restored
		// from a backup: the phone must send everything it has again and pull from the start.
		const check = url.searchParams.get("check");
		if (after > 0 && check) {
			if (!UUID.test(check)) return fail(400, "bad check");
			const [known] = await sql`select seq from edits where id = ${check}`;
			if (!known || Number(known.seq) !== after) return json({ reset: true, edits: [], last: 0 });
		}
		const rows: EditRow[] = await sql`select seq, id, entry_id, batch_id, field, value_json, author, edited_at
			from edits where seq > ${after} order by seq limit ${limit}`;
		const edits = rows.map((r) => ({
			seq: Number(r.seq), id: r.id, entryId: r.entry_id, batchId: r.batch_id, field: r.field,
			value: JSON.parse(r.value_json), author: r.author, editedAt: new Date(r.edited_at).toISOString(),
		}));
		return json({ edits, last: edits.at(-1)?.seq ?? after });
	}

	async function putFile(kind: FileKind, req: Request, id: string, device: Device) {
		const spec = FILE_KINDS[kind];
		const bytes = new Uint8Array(await req.arrayBuffer());
		if (bytes.length === 0 || bytes.length > spec.maxBytes) return fail(413, `file must be 1 byte to ${spec.maxBytes / 1024 / 1024} MB`);
		if (!spec.valid(bytes)) return fail(415, `${spec.label} only`);
		const path = join(photoDir, `${id}.${spec.ext}`);
		if (!(await stat(path).catch(() => null))) {
			const tmp = `${path}.${crypto.randomUUID()}.tmp`;
			await Bun.write(tmp, bytes);
			await rename(tmp, path);
		}
		if (kind === "photos") await sql`insert into photos (id, device_id, bytes) values (${id}, ${device.id}, ${bytes.length}) on conflict (id) do nothing`;
		else await sql`insert into audio (id, device_id, bytes) values (${id}, ${device.id}, ${bytes.length}) on conflict (id) do nothing`;
		return json({ ok: true });
	}

	async function getFile(kind: FileKind, id: string) {
		const spec = FILE_KINDS[kind];
		const file = Bun.file(join(photoDir, `${id}.${spec.ext}`));
		if (!(await file.exists())) return fail(404, "no such file");
		return new Response(file, { headers: { "content-type": spec.type, "cache-control": "private, max-age=31536000, immutable" } });
	}

	async function listDevices(caller: Device) {
		const rows: DeviceRow[] = await sql`select id, name, admin, device_name, app, created_at, last_seen_at, revoked_at
			from devices order by created_at`;
		return json({ devices: rows.map((r) => ({
			id: r.id, name: r.name, admin: r.admin, deviceName: r.device_name, app: r.app, self: r.id === caller.id,
			createdAt: r.created_at, lastSeenAt: r.last_seen_at, revokedAt: r.revoked_at,
		})) });
	}

	async function route(req: Request, ip: string): Promise<Response> {
		const url = new URL(req.url);
		const path = url.pathname;
		const m = req.method;
		if (m === "GET" && path === "/health") {
			await sql`select 1`;
			return new Response("ok");
		}
		if (m === "POST" && path === "/v1/devices") return claimInvite(req, ip);

		const device = await authenticate(req);
		if (device instanceof Response) return device;
		if (m === "GET" && path === "/v1/me") return json({ name: device.name, admin: device.admin });
		if (m === "POST" && path === "/v1/edits") return pushEdits(req, device);
		if (m === "GET" && path === "/v1/edits") return pullEdits(url);
		const file = path.match(/^\/v1\/(photos|audio)\/([0-9a-fA-F-]{36})$/);
		if (file && UUID.test(file[2])) {
			const kind = file[1] as FileKind; // the regex allows only the two keys
			const id = file[2].toLowerCase();
			if (m === "PUT") return putFile(kind, req, id, device);
			if (m === "GET") return getFile(kind, id);
		}

		if (!device.admin) return path.startsWith("/v1/") ? fail(403, "admin only") : fail(404, "not found");
		if (m === "POST" && path === "/v1/invites") {
			const body = await req.json().catch(() => null);
			const name = typeof body?.name === "string" ? body.name.trim().slice(0, 60) : "";
			if (!name) return fail(400, "name required");
			return json({ code: await createInvite(sql, name, body.admin === true, device.name) });
		}
		if (m === "GET" && path === "/v1/devices") return listDevices(device);
		const revoke = path.match(/^\/v1\/devices\/([0-9a-f-]{36})$/i);
		if (m === "DELETE" && revoke && UUID.test(revoke[1])) {
			const rows = await sql`update devices set revoked_at = now() where id = ${revoke[1]} and revoked_at is null returning id`;
			return rows.length ? json({ ok: true }) : fail(404, "no such active device");
		}
		return fail(404, "not found");
	}

	return {
		async init() {
			await mkdir(photoDir, { recursive: true });
		},
		async fetch(req: Request, ip = "local") {
			try {
				return await route(req, ip);
			} catch (err) {
				console.error(req.method, new URL(req.url).pathname, err);
				return fail(500, "server error");
			}
		},
	};
}
