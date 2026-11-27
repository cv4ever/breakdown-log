#!/usr/bin/env bash
# One-time creation of the logbook's CapRover apps on fxtt-vps (machine "contabo").
# Generates the database password into both apps' settings; it is never printed.
# Afterwards deploy the API with: caprover deploy -n contabo -a ocorrencias-api (from server/)
set -euo pipefail
api() { MSYS_NO_PATHCONV=1 caprover api -n contabo -t "$1" -m POST -d "$2" -o /dev/null >/dev/null; }

DB_IMAGE='postgres:17.12-alpine@sha256:526f86d93c6ea08fd3f1fe5605650cacc781b2c6013169a0ad8f42c7d3d84f32'
PW=$(openssl rand -hex 24)
MB=1048576

api /user/apps/appDefinitions/register '{"appName":"ocorrencias-db","hasPersistentData":true}'
api /user/apps/appDefinitions/update "$(jq -nc --arg pw "$PW" --argjson mem $((512 * MB)) '{
	appName: "ocorrencias-db", instanceCount: 1, notExposeAsWebApp: true, containerHttpPort: 80,
	volumes: [{containerPath: "/var/lib/postgresql/data", volumeName: "ocorrencias-db"}],
	envVars: [{key: "POSTGRES_DB", value: "ocorrencias"}, {key: "POSTGRES_USER", value: "ocorrencias"}, {key: "POSTGRES_PASSWORD", value: $pw}],
	serviceUpdateOverride: ({TaskTemplate: {Resources: {Limits: {MemoryBytes: $mem}}}} | tojson)
}')"
caprover deploy -n contabo -a ocorrencias-db -i "$DB_IMAGE"

api /user/apps/appDefinitions/register '{"appName":"ocorrencias-api","hasPersistentData":true}'
# forceSsl is refused until the subdomain has a certificate, so set it in a second update.
api_body() { jq -nc --arg url "postgres://ocorrencias:$PW@srv-captain--ocorrencias-db:5432/ocorrencias" --argjson mem $((256 * MB)) --argjson ssl "$1" '{
	appName: "ocorrencias-api", instanceCount: 1, notExposeAsWebApp: false, containerHttpPort: 3000, forceSsl: $ssl,
	volumes: [{containerPath: "/data/photos", volumeName: "ocorrencias-photos"}],
	envVars: [{key: "DATABASE_URL", value: $url}],
	serviceUpdateOverride: ({TaskTemplate: {Resources: {Limits: {MemoryBytes: $mem}}}} | tojson)
}'; }
api /user/apps/appDefinitions/update "$(api_body false)"
api /user/apps/appDefinitions/enablebasedomainssl '{"appName":"ocorrencias-api"}'
api /user/apps/appDefinitions/update "$(api_body true)"
echo "created ocorrencias-db and ocorrencias-api"
