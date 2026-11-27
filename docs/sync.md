# Sync and API

The phone is the source of truth for what its user sees. The server is a
relay and an archive: it stores every edit from every phone, numbers them,
and hands them out to the others.

## Model: an entry is a list of field edits

Nothing stores an entry as a row of columns. Every save on a phone writes
one **edit** per changed field:

| Field | Value |
|---|---|
| `id` | UUID made on the phone; makes a resend harmless |
| `entryId` | UUID of the entry, made on the phone when the entry is created |
| `batchId` | UUID shared by the edits of one save |
| `field` | one of the fields below |
| `value` | JSON value, `null` clears the field |
| `author` | name of the device's person, from its invite |
| `editedAt` | phone clock at the save, ISO 8601 |
| `seq` | server sequence number, given on arrival; empty while unsent |

Fields: `sector` (`fab`, `estufa`, `carga`, `entrada`, `forno`, `saida`,
`descarga`), `machine`, `type` (`mec`, `ele`), `title`, `fault`, `fix`,
`when` (ISO 8601), `downtime` (minutes), `open` (boolean),
`photo:<photoId>` (true when added, false when removed), `recording` /
`fixRecording` (`{id, seconds, transcript}`: the voice recording that filled
the entry or its fix, audio at `/v1/audio/<id>`), and `deleted` (true when
someone deleted the entry: phones drop it from lists and counts; its edits,
photos and recordings stay on the server, and an edit `deleted: false`
restores it; the timeline shows "Apagada por …" and "Recuperada por …").

The server stores any field named in short camelCase (`^[a-z][A-Za-z0-9]{0,39}$`)
or `photo:<uuid>`, so an app version that adds a field never blocks a
phone's sync while the server is older. Phones ignore fields they don't know,
in the entry and in the timeline.

The entry's current value of a field is the value of its edit with the
highest `seq`. Edits not yet sent count as newer than every sent edit, in
the order they were made. So different fields edited on two phones merge,
and on the same field the edit that reached the server last wins. Every
older value stays in the list, which is the entry's history.

The timeline comes from the batches: the first batch is the creation
("Avaria … (Paulo)"), the batch that set `open` to false is "Solução
registada", and every later batch is "Mário editou: Solução, Tempo parado".
Times come from `editedAt`.

## API

HTTPS, JSON. Every call except `POST /v1/devices` needs
`Authorization: Bearer <device token>`. Phones also send
`X-App: <version> (<versionCode>) <play|sideload|installer>`; the server keeps
the latest per device for the people list. When the server's `MIN_APP_CODE`
is above a phone's versionCode (or the header is missing), every call
answers 426 and the app shows "Esta versão já não sincroniza"; it keeps
working offline.

| Call | Does |
|---|---|
| `POST /v1/devices` `{code, deviceName}` | Trades a one-time invite code for a device token. Returns `{token, name, admin}` |
| `GET /v1/me` | `{name, admin}`; 401 when the device was revoked |
| `POST /v1/edits` `{edits: [...]}` | Stores edits, ignoring ids it already has. The author is the device's person; an admin device may send `author` per edit (used after a restore). Returns `{seqs: {id: seq}}` |
| `GET /v1/edits?after=<seq>&limit=<n>&check=<editId>` | Edits with `seq > after`, oldest first, at most `n` (default and max 1000). Returns `{edits, last}`. `check` is the id of the edit at `after`; if the server no longer has it at that seq, it returns `{reset: true}` (see below) |
| `PUT /v1/photos/<photoId>` (JPEG body) | Stores a photo once; a repeat with the same id is accepted and ignored |
| `GET /v1/photos/<photoId>` | The JPEG |
| `PUT /v1/audio/<recordingId>` (M4A body) | Stores a recording once, like photos |
| `GET /v1/audio/<recordingId>` | The M4A |
| `POST /v1/invites` `{name, admin}` (admin) | Creates an invite. Returns `{code}`, shown once |
| `GET /v1/devices` (admin) | People and their devices with `app` (the last `X-App`); `self` marks the caller's own |
| `DELETE /v1/devices/<id>` (admin) | Revokes a device |
| `GET /health` | `ok` when the database answers |

Invite codes are 8 characters from an alphabet without look-alikes, valid
for 7 days, single use. Tokens are 32 random bytes; the server stores only
SHA-256 hashes of codes and tokens.

Limits: 60 requests per minute per device, 10 invite attempts per hour per
IP address, photos up to 10 MB, recordings up to 20 MB, 1000 edits per push.

## Phone sync

WorkManager runs the sync when a network is available: after every save,
when the app opens, and every 15 minutes in the background. One run pushes
unsent edits, uploads unsent photos, then pulls edits after the last `seq`
it has, page by page. Photos from other phones are fetched when shown.

### After a server restore

A restore from the nightly backup brings back the database as it was the
night before: edits sent since then are gone, and the numbering restarts
lower, so a phone's cursor would skip new edits. Every phone keeps the full
history, so the phones rebuild the server:

1. A phone pulls with `check` = the id of the last edit it pulled. The
   server no longer has that edit at that seq and answers `reset`.
2. The phone marks its edits unsent (admins: everyone's, keeping each
   author; others: only their own, since the server would put their name on
   the rest) and its photos and recordings unuploaded, sends them all (the
   server ignores what it already has), and pulls from 0.

Phones whose last pulled edit survived the restore had nothing newer, so
they carry on normally. One admin phone that has synced since the lost
edits is enough to bring everything back.
