# Prompt-to-app builder

This feature turns a natural-language Android app description into a durable cloud task, generated
source files, a GitHub commit, a GitHub Actions build, and a downloadable APK.

## User flow

1. The Android app sends `POST /api/app-builder/jobs` with a prompt, app name and optional package.
2. The backend creates or selects a GitHub repository, writes a buildable Kotlin/Jetpack Compose
   scaffold, and inserts a durable `build_app` task in Turso.
3. A GitHub Actions worker atomically claims the task. The worker runs OpenCode with the generated
   scaffold, trying the configured free models in order.
4. The worker calls the task-scoped internal apply endpoint. The backend validates every generated
   file, commits the dirty files, ensures `.github/workflows/android-build.yml` exists, and
   dispatches the build using the user's GitHub OAuth token.
5. The Android app polls the durable task, then the build, then resolves the `app-debug-apk`
   artifact automatically. No artifact ID is entered by the user.
6. The APK button opens the backend's short-lived HTTPS download grant.

The phone is not in the execution path. Closing the app or switching off the phone does not stop
the worker, and the task/build state is recovered from the database when the app reconnects.

## API additions

| Method | Path | Purpose |
| --- | --- | --- |
| `POST` | `/api/app-builder/jobs` | Create/select repository, write scaffold, enqueue `build_app` |
| `POST` | `/api/internal/tasks/:taskId/apply` | Worker callback: validate files, commit, dispatch build |
| `GET` | `/api/projects/build/apk?buildId=...` | Resolve the APK artifact automatically |
| `GET` | `/api/projects/build/artifact?...&grant=...` | Browser download with a single-use grant |

The internal apply endpoint requires the task's random callback token. The token is stored only in
the database, is never returned by the task DTO, and expires after 24 hours.

## Model fallback

`cloud/src/providers/opencode-agent.ts` implements `createOpenCodeFallbackAgent`. It runs the real
OpenCode CLI once per model, with a bounded per-model timeout. The worker catalog is:

1. `openrouter/google/gemma-4-26b-a4b-it:free`
2. `openrouter/nvidia/nemotron-3.5-super-vl:free`
3. `opencode/big-pickle`
4. `opencode/beam-free`

`OPENCODE_MODELS` can replace the catalog. Bare model IDs are normalized to the `opencode/` prefix.
A model failure is recorded in the task error only after the whole catalog is exhausted.

## Security boundaries

- GitHub tokens are encrypted at rest and never sent to the Android client or logs.
- The worker receives only provider keys; host secrets are removed by the OpenCode environment
  denylist.
- Generated files are restricted to safe project paths and scanned for secret-like content.
- The generated workflow runs with `contents: read` and contains no secrets.
- The Android client refuses non-HTTPS APK links.
- GitHub reconnection is reported explicitly instead of returning a Cloud session `401`.

## Verification status

| Item | Status | Evidence |
| --- | --- | --- |
| Backend suite | TESTED | `npm test`: 180 tests, 178 passed, 2 skipped (Turso integration needs live credentials) |
| Scaffold builds locally | TESTED | Generated project assembled with Gradle 8.9 and Android SDK 35; `BUILD SUCCESSFUL` |
| Android app/test sources compile | TESTED | `:app:compileDebugKotlin`, `:app:compileDebugAndroidTestKotlin` |
| Worker callback and APK resolution | TESTED | `cloud/tests/app-builder.test.ts` end-to-end HTTP test |
| `build_app` executor dispatch | TESTED | `cloud/tests/task-executor.test.ts` |
| Automatic model fallback under controlled failure | TESTED | `cloud/tests/opencode-agent.test.ts` uses a failing stub model, then a successful model |
| User-token worker dispatch | TESTED | `cloud/tests/dispatch.test.ts` verifies the explicit OAuth token is used when no server dispatch secret exists |
| Live OpenCode/OpenRouter request | NOT RUN | Requires provider keys and a live worker run |
| Live GitHub OAuth/repository/build | NOT RUN | Requires OAuth app credentials and `workflow` scope grant |
| Production deployment of this change | PLANNED | Render auto-deploy follows merge to `main` |

The generated app currently builds and verifies a **debug** APK. Release signing for generated
apps is not enabled by default because a per-project keystore must not be committed. The product
Android app's own release signing is covered by the existing release workflow.
