# AI model fallback — current implementation

Last checked against source at commit `3a2f724` (2026-12-11).

## Runtime order

The backend builds its fallback list in this order:

1. Eleven configured OpenCode models, in the order declared in `cloud/src/ai.ts`.
2. Two configured OpenRouter free models:
   - `baidu/ernie-5.5-flash-preview:free`
   - `google/gemma-4-26b-a4b-it:free`
3. Up to twelve additional OpenRouter models discovered from `https://openrouter.ai/api/v1/models`.

The discovery code accepts only unique model IDs ending in `:free` where both prompt and completion prices are reported as zero. It appends discoveries after the configured list and skips IDs already configured.

## Required configuration

- `OPENCODE_API_KEY`: required for authenticated OpenCode requests.
- `OPENCODE_BASE_URL`: optional; defaults to `http://127.0.0.1:49374`. In a deployed environment this must point to a reachable OpenCode service.
- `OPENROUTER_API_KEY`: required for OpenRouter requests and live catalog discovery.

The API keys are server-side environment variables. They must not be embedded in the Android app or committed to this public repository.

## Switching and retry behavior

- Eligible provider responses include authentication/configuration errors, payment/quota errors, rate limits, and selected temporary server errors (401, 402, 429, 500, 502, 503, 504).
- Rejected transport promises are treated as temporary provider failures and the next candidate is attempted.
- Each attempt has a 20-second timeout by default.
- Retry delay uses bounded exponential backoff (100 ms base, capped at 800 ms).
- Non-eligible errors stop the chain rather than retrying indefinitely.
- The chain is bounded; exhaustion returns an AI fallback error (HTTP 503 at the API boundary).

## Important free-tier limitation

A model marked `:free` or listed by the OpenCode free catalog is not a promise of unlimited usage, permanent availability, or zero rate limits. Providers may impose quotas, concurrency limits, outages, model removals, or change catalog pricing. The application can automatically try another available candidate, but it cannot guarantee that at least one free model will always be available.

## Verification

- `cloud/tests/ai.test.ts` verifies configured OpenCode order, configured OpenRouter order, fallback after eligible errors, stopping on non-eligible errors, transport rejection recovery, and bounded exhaustion.
- `cloud/tests/openrouter-catalog.test.ts` verifies catalog filtering, uniqueness, the twelve-model cap, and safe behavior when catalog discovery fails.
- GitHub Actions on the source checkpoint `3a2f724` passed Android CI, Cloud Backend CI, dependency audit, production readiness, backend image publishing, and dependency graph submission. The documentation-only follow-up branch must pass its own CI before merge.

## Scope not implied by this document

A successful test suite does not prove live provider authentication or live inference. Those require valid server-side provider credentials and reachable provider services. A running Android app also requires a deployed HTTPS backend and a reachable OpenCode service; CI's stubbed integration tests are not live provider verification.
