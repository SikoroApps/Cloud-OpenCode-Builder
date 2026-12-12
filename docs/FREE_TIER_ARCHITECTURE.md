# Zero-cost infrastructure architecture

Status: **IMPLEMENTED and TESTED locally**. Production is **not LIVE** yet: it
needs the account credentials listed in [Setup](#setup). No paid resource is
created by this repository.

This document records the free-tier design, the official limits it depends on,
the cost guards, and the evidence collected on the implementation branch.

## Why the previous deployment shape could not stay

The backend used a local SQLite file at `CLOUD_DB_PATH`. Render Free has an
ephemeral filesystem:

> "Free web services have an ephemeral filesystem. This means that any changes
> to your web service's filesystem (uploaded images, local SQLite databases,
> etc.) are lost every time the service redeploys, restarts, or spins down."
> — [Render, Deploy for Free](https://render.com/docs/free)

Persistent disks are not available on Free:

> "You can attach a persistent disk to a paid Render web service, private
> service, or background worker."
> — [Render, Persistent Disks](https://render.com/docs/disks)

Render's own free Postgres is not a durable choice either: it expires after 30
days. The same Render page says Free Postgres databases "expire 30 days after
creation."

The fix is to keep the web service free and move durable state to a free
database over HTTPS, then run coding jobs outside the sleeping web service.

## Selected stack

| Layer | Service | Plan | Why |
|---|---|---|---|
| HTTP API | Render Free web service | Free | Docker deploy, HTTPS, `/health`, no card upgrade |
| Durable database | Turso Free | Free | SQLite-compatible; the existing schema and SQL stay |
| Coding jobs | GitHub Actions | Free for public repos | Runs OpenCode without the phone or Render |
| Job trigger | `repository_dispatch` plus a 5-minute schedule | Free | Immediate start when configured; schedule is the fallback |
| APK artifacts | GitHub Releases | Free | No bandwidth limit, no 90-day artifact expiry |
| Coding engine | OpenCode CLI with configurable `OPENCODE_MODEL` | Free model | Free model runs without a key; OpenCode Zen key optional; an OpenRouter model can be selected |
| AI provider | OpenRouter free models | Free | Primary planner and text fallback |

```mermaid
flowchart LR
  A[Android app] -->|HTTPS| B[Render Free API]
  B -->|SQL over HTTPS| C[(Turso Free)]
  B -->|optional repository_dispatch| D[GitHub Actions worker]
  D -->|claim / lease / progress| C
  D -->|OpenCode CLI| E[OpenCode coding engine]
  D -->|primary AI planner| F[OpenRouter free models]
  D -->|optional OpenCode HTTP fallback| J[OpenCode Zen/server]
  B -->|commit and push| G[User GitHub repository]
  G -->|Android build workflow| H[Signed APK]
  H -->|release asset| I[Download link]
```

The phone is not in the execution path. The API writes the task to Turso before
it responds. The worker claims the task with a lease. The phone can disconnect,
and the worker keeps going. If the worker crashes, the lease expires and another
run recovers the task.

## Free-tier evidence

### Render Free

> "Render grants 750 Free instance hours to each workspace per calendar month"
>
> "A Free web service consumes these hours as long as it's running (spun-down
> services don't consume Free instance hours)."
> — [Render, Deploy for Free](https://render.com/docs/free)

The blueprint uses `plan: free`, no `disk:` block, and
`CLOUD_WORKER_ENABLED=0`. The free service may sleep after inactivity. That is
acceptable because coding jobs run in GitHub Actions, not in the web service.

### Turso Free

> "Free — $0/month — Databases 100 — Storage 5GB — Monthly Rows Read 500
> Million — Monthly Rows Written 10 Million — Monthly Syncs 3GB"
>
> "Start free, no credit card required."
> — [Turso pricing](https://turso.tech/pricing)

The backend uses the fetch-only `@tursodatabase/serverless` driver. It has no
native dependencies, so it works in the Alpine container:
[`@tursodatabase/serverless`](https://www.npmjs.com/package/@tursodatabase/serverless).

### GitHub Actions

> "The use of standard GitHub-hosted runners is free: In public repositories"
>
> "Private repositories: The runner cost draws from your account or
> organization's included compute usage. Additional usage is billed at standard
> GitHub Actions rates."
> — [GitHub Actions billing](https://docs.github.com/en/billing/managing-billing-for-your-products/managing-billing-for-github-actions/about-billing-for-github-actions)

The repository is public, so standard runners are free. If the repository is
made private, set the account spending limit to **$0** or expect minutes to be
consumed. The worker workflow also has a 30-minute job timeout, a concurrency
group, and a per-run task budget.

### GitHub Releases

> "Up to 1000 release assets may be associated with a single release. Each file
> included in a release must be under 2 GiB. There is no limit on the total size
> of a release, nor bandwidth usage."
> — [GitHub, About releases](https://docs.github.com/en/repositories/releasing-projects-on-github/about-releases)

Release assets are a better APK delivery target than Actions artifacts, which
expire. The Android release workflow now publishes the signed APK, its SHA-256
file and `apk-release-evidence.txt` to a GitHub Release. Manual runs use an
`apk-<run>-<sha>` tag; a pushed `v*` tag uses the tag name. The release URL is
printed in the workflow summary.

### OpenRouter free models

> "free models ... low rate limits (50 requests per day total) and are usually
> not suitable for production use. If you have purchased at least 10 credits,
> the free models will be limited to 1000 requests per day."
> — [OpenRouter FAQ](https://openrouter.ai/docs/faq)

This is an account-wide daily cap, not a per-model cap. The fallback chain
handles per-model failures and rate limits, but it cannot create more than the
account's daily free allowance. The platform must never claim unlimited free
inference. OpenRouter is the primary AI planner, so its daily cap applies to planner requests and to
any coding-CLI model explicitly set to `openrouter/*`. The default OpenCode CLI model does not consume
the OpenRouter allowance unless `OPENCODE_MODEL` is changed.

## What changed in the code

- `cloud/src/turso-sync.ts` — synchronous facade over the async Turso driver.
  A worker thread owns the fetch client; the main thread blocks per query. This
  keeps the existing synchronous data layer unchanged.
- `cloud/src/turso-sync-worker.mjs` — the worker-thread client. It maps
  `run`/`get`/`all`/`exec` to the Turso driver and preserves `changes` and
  `lastInsertRowid`.
- `cloud/src/db.ts` — `getDb()` selects Turso when `TURSO_DATABASE_URL` is set,
  otherwise SQLite. Schema creation and column migrations run on both.
- `cloud/src/worker-cli.ts` — the GitHub Actions entry point. It claims and
  executes up to `CLOUD_WORKER_MAX_TASKS` tasks within a time budget.
- `cloud/src/dispatch.ts` — optional `repository_dispatch` call after a task is
  created or retried. Failures are logged and do not fail the request.
- `.github/workflows/cloud-task-worker.yml` — schedule, dispatch, and manual
  trigger. It installs the backend and the OpenCode CLI, then runs the worker.
- `.github/workflows/android-release.yml` — after signature verification,
  publishes the APK, SHA-256 file and evidence to a GitHub Release.
- `render.yaml` — Free plan, no disk, Turso secrets, worker disabled on Render.
- `cloud/Dockerfile` — `npm ci --omit=dev` so the Turso driver is in the image.

## Setup

### 1. Create the Turso database

Install the Turso CLI using its official instructions:
<https://docs.turso.tech/cli/installation>. Then:

```bash
turso auth login
turso db create sikoro-cloud
turso db show sikoro-cloud --url
turso db tokens create sikoro-cloud
```

Save the `libsql://...` URL and the token. Do not commit them.

### 2. Add GitHub Actions secrets

In the repository: **Settings → Secrets and variables → Actions**.

| Secret | Required | Purpose |
|---|---|---|
| `TURSO_DATABASE_URL` | Yes | Worker database URL |
| `TURSO_AUTH_TOKEN` | Yes | Worker database token |
| `OPENROUTER_API_KEY` | No | Primary AI planner and text fallback |
| `OPENCODE_API_KEY` | No | Optional OpenCode Zen account key; alias `OPENCODE_ZEN_API_KEY`; free CLI models need no key |
| `OPENCODE_MODEL` (variable) | No | Optional coding-CLI model override |
| `OPENCODE_MODELS` (variable) | No | Optional OpenCode HTTP fallback catalog |
| `CLOUD_WORKER_DISPATCH_TOKEN` | No | Sent by Render, not used by Actions |

`CLOUD_WORKER_DISPATCH_TOKEN` is a personal access token for the builder
repository. A classic token needs the `repo` scope; a fine-grained token needs
Contents write access so it can create a repository dispatch event. Store it in
Render, not in the Android app and not in source.

### 3. Deploy the Render blueprint

Create a Render Blueprint from `render.yaml`. Set:

- `TURSO_DATABASE_URL` and `TURSO_AUTH_TOKEN`
- `GITHUB_CLIENT_ID`, `GITHUB_CLIENT_SECRET`
- `GITHUB_TOKEN_ENCRYPTION_KEY` — the Blueprint asks Render to generate a
  base64-encoded 256-bit value; alternatively run `npm run generate:key` in `cloud/`
- `OPENROUTER_API_KEY` — recommended primary AI provider
- `OPENCODE_API_KEY` — optional OpenCode Zen account key; free CLI models need no key
- `CLOUD_WORKER_DISPATCH_TOKEN` — optional

`CLOUD_BASE_URL` and `GITHUB_OAUTH_REDIRECT_URI` are **not required** for a normal
`https://<service>.onrender.com` deployment. The backend derives both from Render's
`RENDER_EXTERNAL_URL`. Set them only for a custom domain; their hosts must match, and the GitHub
OAuth App callback must use the same public URL. The exact runbook is
[`RENDER_DEPLOYMENT.md`](RENDER_DEPLOYMENT.md).

The blueprint sets `CLOUD_REQUIRE_DURABLE_DB=1`. If Turso is missing, the
backend refuses to start instead of silently writing to ephemeral storage. The server also opens
Turso and applies the schema before listening, so a bad URL, token or unreachable database fails the
deploy instead of leaving a healthy-looking service with broken requests.

### 4. Verify

```bash
curl -fsS https://<render-service>/health
# Expected: {"status":"ok"}

gh run list --workflow cloud-task-worker.yml --limit 5
# Expected: a successful run whose summary lists task_started/task_succeeded
# and whose cloud-task-worker-log artifact is available.
```

Create a task from the Android app or the API. The task row must appear in
Turso, the worker run must claim it, and the app must show progress after a
reconnect. If dispatch is not configured, the scheduled run picks the task up
within about five minutes (GitHub can delay scheduled runs).

Check the durable row directly:

```bash
turso db shell sikoro-cloud \
  "select id, status, progress, lease_owner from cloud_tasks order by created_at desc limit 5;"
```

A successful task has `status = 'succeeded'` and `progress = 100`. A task left
in `running` after a crashed worker is reclaimed when its lease expires; the
next worker run retries it up to `max_attempts`. Do not call the deployment
healthy until `/health` is 200 and the worker summary shows a real task.

## Cost guards

- `plan: free` and no `disk:` in `render.yaml`.
- `CLOUD_WORKER_ENABLED=0` on Render; the free web service never runs long jobs.
- `CLOUD_REQUIRE_DURABLE_DB=1` prevents an ephemeral SQLite production deploy.
- Worker limits: 2 tasks per run, 15-minute budget, 30-minute job timeout,
  one concurrent worker.
- No paid model IDs are configured. OpenRouter free models are primary; OpenCode Zen free models follow.
- Keep the repository public, or set the GitHub Actions spending limit to $0.
- Do not add a payment method to Render, Turso, or OpenRouter if the requirement
  is a hard zero-cost guarantee.
- Watch Turso storage and row counts. The Free plan is $0/month; exceeding its
  allowances requires moving to a paid plan.

## Limits and honest failure modes

- **Render cold start:** a sleeping Free service takes time to answer the first
  request. The Android client must tolerate a slow first response.
- **Turso free allowances:** 5 GB storage, 500 million rows read per month,
  10 million rows written per month. Large generated projects or many users can
  exceed these.
- **Synchronous bridge:** each query blocks the Node event loop while the worker
  thread waits on HTTPS. This is acceptable for a small free deployment. For
  higher concurrency, migrate the data layer to async or use a database with a
  synchronous driver.
- **GitHub schedule:** scheduled workflows are best-effort and can be delayed.
  `repository_dispatch` is the low-latency path when configured.
- **OpenRouter free cap:** 50 requests per day without purchased credits. The
  fallback pool cannot exceed the account cap.
- **No physical-device test:** the APK still needs installation on a compatible
  Android device. That cannot be claimed from CI.

## Evidence collected

All commands were run on the implementation branch.

1. Full backend suite: `165` pass, `2` skipped (the Turso tests skip when no
   local Turso server is configured), `0` fail.
2. Turso integration test against a real local `turso dev` server:
   `tests/turso-db.test.ts` — `2` pass, `0` fail. It covers schema creation,
   user/project/file persistence, atomic claim, heartbeat, completion,
   cancellation, retry, expired-lease recovery, and in-place migration of an
   older `cloud_tasks` table.
3. Real worker run against Turso with the OpenCode CLI:
   - task `worker-task` moved `queued → running → succeeded`
   - result:
     `{"engine":"opencode-cli","model":"opencode/big-pickle","changedFiles":["hello.txt"],...}`
   - project file stored in Turso:
     `hello.txt` = `hello from turso worker`
4. `npm audit --omit=dev --audit-level=high`: `0` vulnerabilities.
5. `npm run typecheck`: clean.
6. Production image (`cloud/Dockerfile`, `npm ci --omit=dev`) ran against Turso:
   `/health` returned 200; a task created through the API was still readable
   after the container was replaced with a new one on the same Turso database;
   a one-off worker container ran OpenCode and stored `container.txt` =
   `hello from container worker` with status `succeeded`.
7. GitHub Actions `Cloud Backend CI` run
   [`48950273862`](https://github.com/SikoroApps/Cloud-OpenCode-Builder/actions/runs/48950273862)
   succeeded. The `turso-integration` job ran 2/2 tests against a real `turso dev`
   server; the `test` job ran 167 tests: 165 pass, 2 skipped, 0 fail.
8. GitHub Actions `Android CI` run
   [`48950273900`](https://github.com/SikoroApps/Cloud-OpenCode-Builder/actions/runs/48950273900)
   succeeded, including the `verify` job, the HTTPS backend integration job and
   the emulator app-launch smoke test.
9. Phase 11 worker hardening: a fresh task `worker-proof-task` was seeded in
   Turso and claimed by `worker-cli.ts` with the real `opencode` CLI
   (`opencode/big-pickle`). It moved `queued → running → succeeded`, wrote
   `worker-proof.txt` with the exact requested content, and stored the file as a
   dirty project file. The OpenCode child environment was checked to contain no
   GitHub, Turso, database-URL or Render secrets.
10. Phase 11 dependency audit: the default branch SBOM (375 Maven packages)
   exposed 17 vulnerable package versions across 45 advisories (Netty, Guava,
   protobuf and commons-lang3). Patched versions are forced in
   `android/build.gradle.kts`; the `verifyForcedDependencies` Gradle task passed
   in CI, proving the resolved buildscript classpath uses them.
   `scripts/audit-dependencies.mjs` checks 34 pinned coordinates with no
   findings. Dependabot must re-submit the graph after merge to close its alerts.
11. Phase 11 test-only signing smoke: run
   [`48913957747`](https://github.com/SikoroApps/Cloud-OpenCode-Builder/actions/runs/48913957747)
   assembled the release APK with an ephemeral test key and verified APK
   Signature Scheme v2 with `apksigner`. Package
   `com.sikorokoro44.cloudopencode`, versionCode 1, versionName 0.1.0,
   minSdk 26, targetSdk 35, 1,567,651 bytes, SHA-256
   `13c5b3f53f5c52979c86a279bea56f4d38611d3e9f34063480d6dfb405aedff5`.
   The artifact is `app-release-test-signed`. It is **not** a production
   release: the key is ephemeral, and production signing still needs the four
   protected signing secrets.
12. Phase 11 CI: `Cloud Backend CI` run
   [`48910455499`](https://github.com/SikoroApps/Cloud-OpenCode-Builder/actions/runs/48910455499)
   passed `turso-integration` and `test`; `Android CI` run
   [`48910455478`](https://github.com/SikoroApps/Cloud-OpenCode-Builder/actions/runs/48910455478)
   passed `verify` (including `verifyForcedDependencies`), the HTTPS backend
   integration test and the emulator smoke test; `Dependency audit` run
   [`48910455559`](https://github.com/SikoroApps/Cloud-OpenCode-Builder/actions/runs/48910455559)
   passed.
13. The production-shaped `cloud-opencode:phase11` image built locally and its
   `/health` endpoint returned `{"status":"ok"}` with the worker disabled.
14. The signing smoke run also installed the test-signed release APK on an API
   35 x86_64 emulator (`Success`), launched
   `com.sikorokoro44.cloudopencode/.MainActivity` (`Status: ok`) and confirmed
   it as `topResumedActivity`. This is emulator evidence, not a physical-device
   test.

Not yet verified: Render deployment, GitHub Actions worker run on GitHub,
production APK download and signature, and physical-device installation. Those
need the credentials and a device.
