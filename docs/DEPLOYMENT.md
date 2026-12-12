# Cloud backend deployment contract

This document describes the only supported deployment shape for the Cloud OpenCode backend. It
contains no secret values and never asks for secrets to be pasted into chat or source files.

## Runtime

- Image: build from `cloud/Dockerfile` (`node:22-alpine`).
- Process: non-root `node` user.
- Listen: `HOST=0.0.0.0`, `PORT=8080` by default.
- Health: `GET /health` returns `{"status":"ok"}`; the Dockerfile includes a `HEALTHCHECK`.
- Persistence: use Turso (`TURSO_DATABASE_URL` + `TURSO_AUTH_TOKEN`) or SQLite at `CLOUD_DB_PATH`
  (default `/data/cloud-opencode-backend.sqlite` in the image). SQLite requires a durable volume at
  `/data`; losing it loses users, sessions and project state. Render Free has no persistent disk, so
  the free deployment uses Turso. See [`FREE_TIER_ARCHITECTURE.md`](FREE_TIER_ARCHITECTURE.md).
- TLS: terminate HTTPS at the hosting platform or a reverse proxy. The Android client rejects
  non-HTTPS backend URLs.

## Zero-cost deployment

The supported zero-cost shape is Render Free (HTTPS API) + Turso Free (durable database) + GitHub
Actions (coding jobs). `render.yaml` already uses `plan: free`, no disk, `CLOUD_WORKER_ENABLED=0` and
`CLOUD_REQUIRE_DURABLE_DB=1`. Do not attach a disk to a Free service: persistent disks are a paid
Render feature. Setup, limits and cost guards are in
[`FREE_TIER_ARCHITECTURE.md`](FREE_TIER_ARCHITECTURE.md); the exact Render runbook, variables and
troubleshooting are in [`RENDER_DEPLOYMENT.md`](RENDER_DEPLOYMENT.md).

## Build and run

```sh
cd cloud
docker build -t cloud-opencode-backend:local .
docker run --rm -p 8080:8080 \
  -v cloud-opencode-data:/data \
  -e GITHUB_CLIENT_ID \
  -e GITHUB_CLIENT_SECRET \
  -e GITHUB_OAUTH_REDIRECT_URI \
  -e GITHUB_TOKEN_ENCRYPTION_KEY \
  -e CLOUD_BASE_URL \
  -e OPENCODE_API_KEY \
  cloud-opencode-backend:local
```

Use the platform's secret store for every `-e` value. Do not write a `.env` file into a public
repository, Docker layer, CI log or client build.

## Deployable image and single-host HTTPS setup

The `Publish backend image` GitHub Actions workflow builds `cloud/Dockerfile` on every push to
`main` and pushes a deployable container to GHCR using the built-in `GITHUB_TOKEN` (no external
credential):

```text
ghcr.io/<lowercase-owner>/cloud-opencode-backend:latest
ghcr.io/<lowercase-owner>/cloud-opencode-backend:sha-<commit>
```

For a single Linux host with Docker Compose and a public DNS domain, `deploy/docker-compose.yml`
and `deploy/Caddyfile` provide the complete runtime shape: the backend listens only on
`127.0.0.1:8080`, SQLite persists in the `backend-data` volume, and Caddy terminates HTTPS with an
automatic certificate. Simplest setup:

1. Point the domain's A/AAAA records at the host and open ports 80/443.
2. Copy `deploy/.env.example` to `deploy/.env` on the host and fill in the values there using the
   platform's secret store. `deploy/.env` is ignored by Git and must never be committed.
3. From the host's `deploy` directory: `docker compose up -d`.
4. Verify: `curl -fsS https://<CLOUD_DOMAIN>/health`.
5. Run `npm run check:deployment` against the deployed environment; it prints only booleans and
   blocker codes.
6. For a signed release in a generated app repository, check secret names only with
   `node scripts/check-signing-secrets.mjs <owner>/<app-repo>`.

Caddy waits for the backend container's Docker `HEALTHCHECK` to report healthy before starting, so a
broken backend does not receive HTTPS traffic. The backend port is bound to `127.0.0.1` only; public
traffic must go through Caddy.

GHCR packages may default to private. If the host should pull anonymously, set the package
visibility to public in the GitHub Packages settings. Otherwise authenticate the host with a token
that has `read:packages`. Anonymous manifest access returned HTTP 401 during Phase 5 verification,
so anonymous pulling was not confirmed.

This is a deployment shape and a published artifact, **not** a claim that a live deployment exists.
A host, DNS domain and configured secrets are still required, and no credential is requested here.

## Environment variables

| Variable | Purpose |
| --- | --- |
| `PORT`, `HOST` | Bind address; defaults are `8080` and `0.0.0.0`. |
| `CLOUD_DB_PATH` | SQLite path for local or paid-volume deployments; ignored when Turso is configured. |
| `TURSO_DATABASE_URL`, `TURSO_AUTH_TOKEN` | Turso database URL and token; enables durable storage without a disk. A remote URL needs both. |
| `CLOUD_REQUIRE_DURABLE_DB` | Set to `1` in production to refuse startup when Turso is missing. |
| `CLOUD_WORKER_ENABLED` | `1` runs the in-process worker (paid/VM hosts); `0` leaves jobs to GitHub Actions. |
| `CLOUD_WORKER_REPO`, `CLOUD_WORKER_DISPATCH_TOKEN` | Optional immediate `repository_dispatch` trigger for the Actions worker. |
| `CLOUD_BASE_URL` | Public HTTPS base URL used for browser download links and OAuth. On Render it defaults to `RENDER_EXTERNAL_URL`; set it only for a custom domain. |
| `RENDER_EXTERNAL_URL` | Render supplies this automatically; the backend uses it when `CLOUD_BASE_URL` is absent. |
| `GITHUB_CLIENT_ID`, `GITHUB_CLIENT_SECRET` | OAuth App credentials. |
| `GITHUB_OAUTH_REDIRECT_URI` | HTTPS callback URL. On Render it defaults to `<base>/api/github/oauth/callback`; set it only to override that value. |
| `GITHUB_TOKEN_ENCRYPTION_KEY` | Base64 of 32 random bytes for AES-256-GCM token storage. |
| `GITHUB_APP_CALLBACK_URL` | Mobile deep link used after OAuth redirects. |
| `OPENROUTER_API_KEY` | Primary AI provider for live file planning and text fallback. |
| `OPENCODE_API_KEY` | Optional OpenCode Zen account key; alias `OPENCODE_ZEN_API_KEY`. Free CLI models need no key. |
| `OPENCODE_BASE_URL` | Optional external OpenCode server for the HTTP fallback. Not needed by the CLI. |
| `OPENCODE_MODEL` | Optional coding-CLI model; default `opencode/big-pickle`, or `openrouter/<model>` for OpenRouter. |
| `OPENCODE_MODELS` | Optional comma-separated OpenCode HTTP fallback catalog; model IDs only, no `opencode/` prefix. |
| `RATE_LIMIT_ENABLED` | Defaults to `1`; set to `0` only for isolated local tests. |
| `TRUST_PROXY` | Set to `1` when Caddy is the sole public entry point, so per-client limits use `X-Forwarded-For`; otherwise spoofable proxy headers are ignored. |

Repository Actions secrets for generated Android workflows are listed in
`docs/SECURITY.md` and `docs/PHASE_4.md`. Their values are never read by this backend.

## Masked readiness checks

```sh
cd cloud
npm run check:config              # presence/format only; no values printed
npm run check:deployment          # adds writable-directory and HTTPS health URL checks
npm run check:deployment -- --require-live  # exits 1 when live prerequisites are missing
```

`DEPLOYMENT_HEALTH_URL` may be set to the deployed HTTPS `/health` URL. The checker records only
its scheme and HTTP status. It never prints the URL, credentials, tokens or keys.

`GET /api/config/readiness` returns the same masked configuration summary to an authenticated user.

### Production fail-fast validation

When the container runs with `NODE_ENV=production` (the Dockerfile default),
`cloud/src/config-validation.ts` refuses to start the backend if any of these are unsafe:

- `CLOUD_BASE_URL` is not HTTPS. On Render it is derived from `RENDER_EXTERNAL_URL` when absent.
- Rate limiting is disabled or proxy trust is not enabled behind the HTTPS reverse proxy.
- `CLOUD_REQUIRE_DURABLE_DB=1` and `TURSO_DATABASE_URL` is missing.
- `TURSO_DATABASE_URL` is a loopback host in production, or a remote URL has no `TURSO_AUTH_TOKEN`.
- GitHub OAuth is partially configured or incomplete.
- `GITHUB_OAUTH_REDIRECT_URI` does not use `https`, has a path other than
  `/api/github/oauth/callback`, or has a host different from `CLOUD_BASE_URL`.
- `GITHUB_APP_CALLBACK_URL` does not use the `cloudopencode:` scheme.

The thrown message contains only a stable error code, never a URL, token, key or secret value.
After validation, the server opens the configured database and applies the idempotent schema before
it starts listening. A bad Turso URL, token or unreachable database therefore fails the deploy with
`database_initialization_failed` instead of serving a healthy `/health` while every request fails.
The driver error is intentionally not logged because it can contain connection details.

### Release readiness gate

From a machine authenticated to GitHub CLI:

```sh
cd cloud
APP_REPO=<owner>/<app-repo> npm run check:release
```

It checks signing secret **names** with `gh secret list`, validates that `CLOUD_BASE_URL` is HTTPS,
checks its `/health` status, and reports whether a provider key name is present. It prints only
booleans, blocker codes and HTTP status. The manual `Release readiness` workflow performs the same
check with secret references; an optional `RELEASE_READINESS_TOKEN` secret with permission to list
target-repository secrets is needed when the built-in Actions token lacks that permission.

## Deployment gate

A deployment may be called live only when all of the following are true:

1. The container is running from a built image with a persistent `/data` volume.
2. `CLOUD_BASE_URL` is the real HTTPS domain.
3. The HTTPS `/health` URL returns HTTP 200.
4. GitHub OAuth values and a valid 32-byte encryption key are present.
5. At least one AI provider key is present.
6. Signing secrets are configured as protected GitHub Actions secrets in the app repository.

Until those are observed, the deployment is **not** claimed as live.
