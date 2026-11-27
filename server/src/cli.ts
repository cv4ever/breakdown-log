// Admin tasks run inside the container: bun src/cli.ts invite "<name>" [--admin]
import { createInvite } from "./app";
import { connect, migrate } from "./db";

const [command, name, flag] = process.argv.slice(2);
if (command !== "invite" || !name) {
	console.error('usage: bun src/cli.ts invite "<name>" [--admin]');
	process.exit(2);
}
const sql = connect();
await migrate(sql);
const code = await createInvite(sql, name, flag === "--admin", "cli");
console.log(`Invite for ${name}${flag === "--admin" ? " (admin)" : ""}: ${code} (valid 7 days, single use)`);
await sql.close();
