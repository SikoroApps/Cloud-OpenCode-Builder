import test from "node:test";
import assert from "node:assert/strict";
import { loadConfig } from "../src/config.ts";
import { validateCloudConfig } from "../src/config-validation.ts";

function withEnv(values: Record<string, string | undefined>, run: () => void): void {
  const saved = { ...process.env };
  for (const [key, value] of Object.entries(values)) {
    if (value === undefined) delete process.env[key];
    else process.env[key] = value;
  }
  try {
    run();
  } finally {
    for (const key of Object.keys(process.env)) {
      if (!(key in saved)) delete process.env[key];
    }
    Object.assign(process.env, saved);
  }
}

test("a loopback Turso URL needs no auth token", () => {
  withEnv({ TURSO_DATABASE_URL: "http://127.0.0.1:8080", TURSO_AUTH_TOKEN: undefined }, () => {
    const config = loadConfig();
    assert.equal(config.database.backend, "turso");
    assert.equal(config.database.tursoAuthTokenSet, false);
  });
});

test("remote plain-HTTP Turso URLs are rejected", () => {
  withEnv({ TURSO_DATABASE_URL: "http://turso.example.com", TURSO_AUTH_TOKEN: "token" }, () => {
    assert.throws(() => loadConfig(), /loopback/);
  });
});

test("a remote Turso URL requires an auth token", () => {
  withEnv({ TURSO_DATABASE_URL: "libsql://example.turso.io", TURSO_AUTH_TOKEN: undefined }, () => {
    assert.throws(() => loadConfig(), /TURSO_AUTH_TOKEN/);
  });
});

test("a remote Turso URL with a token is accepted", () => {
  withEnv({ TURSO_DATABASE_URL: "libsql://example.turso.io", TURSO_AUTH_TOKEN: "token" }, () => {
    const config = loadConfig();
    assert.equal(config.database.backend, "turso");
    assert.equal(config.database.tursoAuthTokenSet, true);
  });
});

test("production refuses SQLite when durable storage is required", () => {
  withEnv(
    {
      NODE_ENV: "production",
      CLOUD_BASE_URL: "https://example.test",
      RATE_LIMIT_ENABLED: "1",
      TRUST_PROXY: "1",
      CLOUD_REQUIRE_DURABLE_DB: "1",
      TURSO_DATABASE_URL: undefined,
      TURSO_AUTH_TOKEN: undefined,
    },
    () => {
      const config = loadConfig();
      assert.match(validateCloudConfig(config) ?? "", /TURSO_DATABASE_URL/);
    },
  );
});

test("production accepts Turso with the free-tier worker disabled", () => {
  withEnv(
    {
      NODE_ENV: "production",
      CLOUD_BASE_URL: "https://example.test",
      RATE_LIMIT_ENABLED: "1",
      TRUST_PROXY: "1",
      CLOUD_REQUIRE_DURABLE_DB: "1",
      CLOUD_WORKER_ENABLED: "0",
      TURSO_DATABASE_URL: "libsql://example.turso.io",
      TURSO_AUTH_TOKEN: "token",
      GITHUB_CLIENT_ID: "client",
      GITHUB_CLIENT_SECRET: "secret",
      GITHUB_OAUTH_REDIRECT_URI: "https://example.test/api/github/oauth/callback",
      GITHUB_TOKEN_ENCRYPTION_KEY: Buffer.alloc(32, 7).toString("base64"),
    },
    () => {
      const config = loadConfig();
      assert.equal(config.database.backend, "turso");
      assert.equal(config.workerEnabled, false);
      assert.equal(validateCloudConfig(config), null);
    },
  );
});

test("Render's external URL supplies the base URL and OAuth callback", () => {
  withEnv(
    {
      NODE_ENV: "production",
      RENDER_EXTERNAL_URL: "https://cloud-opencode.onrender.com",
      CLOUD_BASE_URL: undefined,
      GITHUB_OAUTH_REDIRECT_URI: undefined,
      RATE_LIMIT_ENABLED: "1",
      TRUST_PROXY: "1",
      CLOUD_REQUIRE_DURABLE_DB: "1",
      CLOUD_WORKER_ENABLED: "0",
      TURSO_DATABASE_URL: "libsql://example.turso.io",
      TURSO_AUTH_TOKEN: "token",
      GITHUB_CLIENT_ID: "client",
      GITHUB_CLIENT_SECRET: "secret",
      GITHUB_TOKEN_ENCRYPTION_KEY: Buffer.alloc(32, 7).toString("base64"),
    },
    () => {
      const config = loadConfig();
      assert.equal(config.baseUrl, "https://cloud-opencode.onrender.com");
      assert.equal(config.github.redirectUri, "https://cloud-opencode.onrender.com/api/github/oauth/callback");
      assert.equal(validateCloudConfig(config), null);
    },
  );
});

test("an explicit base URL overrides Render's external URL", () => {
  withEnv(
    {
      RENDER_EXTERNAL_URL: "https://render-name.onrender.com",
      CLOUD_BASE_URL: "https://builder.example.test/",
      GITHUB_OAUTH_REDIRECT_URI: undefined,
    },
    () => {
      const config = loadConfig();
      assert.equal(config.baseUrl, "https://builder.example.test");
      assert.equal(config.github.redirectUri, "https://builder.example.test/api/github/oauth/callback");
    },
  );
});

test("an explicit OAuth callback overrides the derived callback", () => {
  withEnv(
    {
      RENDER_EXTERNAL_URL: "https://render-name.onrender.com",
      GITHUB_OAUTH_REDIRECT_URI: "https://auth.example.test/api/github/oauth/callback",
    },
    () => {
      const config = loadConfig();
      assert.equal(config.github.redirectUri, "https://auth.example.test/api/github/oauth/callback");
    },
  );
});

test("Turso URL and token are trimmed before use", () => {
  withEnv(
    {
      TURSO_DATABASE_URL: "  libsql://example.turso.io  ",
      TURSO_AUTH_TOKEN: "  token  ",
    },
    () => {
      const config = loadConfig();
      assert.equal(config.database.backend, "turso");
      assert.equal(config.database.tursoLoopback, false);
      assert.equal(config.database.tursoAuthTokenSet, true);
    },
  );
});

test("a malformed Turso URL is rejected at startup", () => {
  withEnv({ TURSO_DATABASE_URL: "libsql://", TURSO_AUTH_TOKEN: "token" }, () => {
    assert.throws(() => loadConfig(), /TURSO_DATABASE_URL must be an absolute URL/);
  });
});

test("production rejects a loopback Turso URL", () => {
  withEnv(
    {
      NODE_ENV: "production",
      CLOUD_BASE_URL: "https://example.test",
      RATE_LIMIT_ENABLED: "1",
      TRUST_PROXY: "1",
      CLOUD_REQUIRE_DURABLE_DB: "1",
      TURSO_DATABASE_URL: "http://127.0.0.1:8080",
      TURSO_AUTH_TOKEN: undefined,
      GITHUB_CLIENT_ID: "client",
      GITHUB_CLIENT_SECRET: "secret",
      GITHUB_TOKEN_ENCRYPTION_KEY: Buffer.alloc(32, 7).toString("base64"),
    },
    () => {
      const config = loadConfig();
      assert.equal(validateCloudConfig(config), "TURSO_DATABASE_URL must not use a loopback host in production");
    },
  );
});

test("OpenCode Zen alias and explicit server URL are recorded", () => {
  withEnv(
    {
      TURSO_DATABASE_URL: undefined,
      TURSO_AUTH_TOKEN: undefined,
      OPENCODE_API_KEY: undefined,
      OPENCODE_ZEN_API_KEY: "opencode-zen-marker",
      OPENCODE_BASE_URL: "https://opencode.example.invalid",
    },
    () => {
      const config = loadConfig();
      assert.equal(config.openCodeApiKey, "opencode-zen-marker");
      assert.equal(config.openCodeBaseUrlSet, true);
    },
  );
});
