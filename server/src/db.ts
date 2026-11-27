import { SQL } from "bun";

export function connect(url = process.env.DATABASE_URL) {
	if (!url) throw new Error("DATABASE_URL is not set");
	return new SQL({ url, max: 10 });
}

/** Idempotent schema; runs at every start. */
export async function migrate(sql: SQL) {
	await sql.unsafe(`
		create table if not exists invites (
			code_hash text primary key,
			name text not null,
			admin boolean not null default false,
			created_by text not null,
			created_at timestamptz not null default now(),
			expires_at timestamptz not null,
			used_at timestamptz
		);
		create table if not exists devices (
			id uuid primary key default gen_random_uuid(),
			token_hash text not null unique,
			name text not null,
			admin boolean not null default false,
			device_name text not null default '',
			created_at timestamptz not null default now(),
			last_seen_at timestamptz,
			revoked_at timestamptz
		);
		create table if not exists edits (
			seq bigserial primary key,
			id uuid not null unique,
			entry_id uuid not null,
			batch_id uuid not null,
			field text not null,
			value_json text not null,
			author text not null,
			edited_at timestamptz not null,
			device_id uuid not null references devices (id),
			received_at timestamptz not null default now()
		);
		create index if not exists edits_entry on edits (entry_id);
		create table if not exists photos (
			id uuid primary key,
			device_id uuid not null references devices (id),
			bytes integer not null,
			received_at timestamptz not null default now()
		);
		create table if not exists audio (
			id uuid primary key,
			device_id uuid not null references devices (id),
			bytes integer not null,
			received_at timestamptz not null default now()
		);
		alter table devices add column if not exists app text;
	`);
}
