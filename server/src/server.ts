import { createApp } from "./app";
import { connect, migrate } from "./db";

const sql = connect();
await migrate(sql);
// MIN_APP_CODE: phones with an older versionCode get 426 and show "Atualize a app" (docs/release.md).
const app = createApp({ sql, photoDir: process.env.PHOTO_DIR ?? "/data/photos", minAppCode: Number(process.env.MIN_APP_CODE ?? 0) });
await app.init();

const server = Bun.serve({
	port: Number(process.env.PORT ?? 3000),
	maxRequestBodySize: 11 * 1024 * 1024,
	// CapRover's nginx sets X-Forwarded-For; the socket address is nginx.
	fetch: (req, srv) => app.fetch(req, req.headers.get("x-forwarded-for")?.split(",")[0].trim() || srv.requestIP(req)?.address || "unknown"),
});
console.log(`logbook API on :${server.port}`);
