import { Buffer } from "node:buffer";

export interface CloudConfig {
  port: number;
  host: string;
  baseUrl: string;
  openCodeBaseUrl: string;
  openCodeApiKey: string;
  openRouterApiKey: string;
  github: GithubConfig;
  rateLimitEnabled: boolean;
  trustProxy: boolean;
  workerEnabled: boolean;
  workerPollMs: number;
  workerLeaseMs: number;
  taskMaxAttempts: number;
  codingEngine: "auto" | "opencode" | "ai";
  openCodeCli: string;
  openCodeModel: string;
  database: {
    backend: "turso" | "sqlite";
    tursoUrlSet: boolean;
    tursoAuthTokenSet: boolean;
    sqlitePath: string;
  };
  workerDispatch: {
    repo: string;
    tokenSet: boolean;
  };
}

export interface GithubConfig {
  clientId: string;
  clientSecret: string;
  redirectUri: string;
  appCallbackUrl: string;
  apiBaseUrl: string;
  authBaseUrl: string;
  tokenEncryptionKey: Buffer | null;
}

const DEFAULTS = {
  port: 8080,
  host: "0.0.0.0",
  baseUrl: "http://localhost:8080",
  openCodeBaseUrl: "http://127.0.0.1:49374",
  openCodeApiKey: "",
  openRouterApiKey: "",
  githubApiBaseUrl: "https://api.github.com",
  githubAuthBaseUrl: "https://github.com",
  githubAppCallbackUrl: "cloudopencode://github/callback",
};

function loadTokenEncryptionKey(): Buffer | null {
  const encoded = process.env.GITHUB_TOKEN_ENCRYPTION_KEY;
  if (!encoded) return null;
  const key = Buffer.from(encoded, "base64");
  if (key.length !== 32) throw new Error("GITHUB_TOKEN_ENCRYPTION_KEY must decode to 32 bytes");
  return key;
}

export function loadConfig(): CloudConfig {
  const port = Number(process.env.PORT || DEFAULTS.port);
  const host = process.env.HOST || DEFAULTS.host;
  const baseUrl = process.env.CLOUD_BASE_URL || DEFAULTS.baseUrl;
  const openCodeBaseUrl = process.env.OPENCODE_BASE_URL || DEFAULTS.openCodeBaseUrl;
  const openCodeApiKey = process.env.OPENCODE_API_KEY || DEFAULTS.openCodeApiKey;
  const openRouterApiKey = process.env.OPENROUTER_API_KEY || DEFAULTS.openRouterApiKey;
  const codingEngineRaw = (process.env.CODING_ENGINE || "auto").toLowerCase();
  const codingEngine = codingEngineRaw === "opencode" || codingEngineRaw === "ai" ? codingEngineRaw : "auto";
  const workerEnabled = (process.env.CLOUD_WORKER_ENABLED ?? (process.env.NODE_ENV === "production" ? "1" : "0")) !== "0";
  const redirectUri = process.env.GITHUB_OAUTH_REDIRECT_URI || "";
  const tursoDatabaseUrl = process.env.TURSO_DATABASE_URL || "";
  const tursoAuthToken = process.env.TURSO_AUTH_TOKEN || "";
  if (tursoDatabaseUrl && !/^(libsql|turso|https):\/\//.test(tursoDatabaseUrl) && !/^http:\/\/(127\.0\.0\.1|localhost|\[::1\])(:|\/|$)/.test(tursoDatabaseUrl)) {
    throw new Error("TURSO_DATABASE_URL must use libsql://, https://, or a loopback http:// URL");
  }
  if (
    tursoDatabaseUrl &&
    !tursoAuthToken &&
    !/^http:\/\/(127\.0\.0\.1|localhost|\[::1\])(:|\/|$)/.test(tursoDatabaseUrl)
  ) {
    throw new Error("TURSO_AUTH_TOKEN is required for remote Turso databases");
  }
  if (redirectUri && !/^https:\/\//.test(redirectUri)) {
    throw new Error("GITHUB_OAUTH_REDIRECT_URI must use https");
  }
  const github: GithubConfig = {
    clientId: process.env.GITHUB_CLIENT_ID || "",
    clientSecret: process.env.GITHUB_CLIENT_SECRET || "",
    redirectUri,
    appCallbackUrl: process.env.GITHUB_APP_CALLBACK_URL || DEFAULTS.githubAppCallbackUrl,
    apiBaseUrl: process.env.GITHUB_API_BASE_URL || DEFAULTS.githubApiBaseUrl,
    authBaseUrl: process.env.GITHUB_AUTH_BASE_URL || DEFAULTS.githubAuthBaseUrl,
    tokenEncryptionKey: loadTokenEncryptionKey(),
  };
  if (!Number.isFinite(port) || port <= 0 || port > 65535) throw new Error("Invalid PORT");
  if (!/^https?:\/\//.test(baseUrl)) throw new Error("CLOUD_BASE_URL must be an absolute http(s) URL");
  if (!/^https?:\/\//.test(openCodeBaseUrl)) throw new Error("OPENCODE_BASE_URL must be an absolute http(s) URL");
  if (!/^https:\/\//.test(github.apiBaseUrl)) throw new Error("GITHUB_API_BASE_URL must use https");
  if (!/^https:\/\//.test(github.authBaseUrl)) throw new Error("GITHUB_AUTH_BASE_URL must use https");
  if (!/^[a-z][a-z0-9+.-]*:\/\/\S+$/i.test(github.appCallbackUrl)) {
    throw new Error("GITHUB_APP_CALLBACK_URL must be an absolute URL");
  }
  return {
    port,
    host,
    baseUrl,
    openCodeBaseUrl,
    openCodeApiKey,
    openRouterApiKey,
    github,
    rateLimitEnabled: (process.env.RATE_LIMIT_ENABLED ?? "1") !== "0",
    trustProxy: (process.env.TRUST_PROXY ?? "0") === "1",
    workerEnabled,
    workerPollMs: Math.max(50, Number(process.env.WORKER_POLL_MS || 2_000)),
    workerLeaseMs: Math.max(1_000, Number(process.env.WORKER_LEASE_MS || 30_000)),
    taskMaxAttempts: Math.max(1, Math.min(Number(process.env.TASK_MAX_ATTEMPTS || 3), 10)),
    codingEngine,
    openCodeCli: process.env.OPENCODE_CLI || "",
    openCodeModel: process.env.OPENCODE_MODEL || "opencode/big-pickle",
    database: {
      backend: tursoDatabaseUrl ? "turso" : "sqlite",
      tursoUrlSet: Boolean(tursoDatabaseUrl),
      tursoAuthTokenSet: Boolean(tursoAuthToken),
      sqlitePath: process.env.CLOUD_DB_PATH || "cloud-opencode-backend.sqlite",
    },
    workerDispatch: {
      repo: process.env.CLOUD_WORKER_REPO || "",
      tokenSet: Boolean(process.env.CLOUD_WORKER_DISPATCH_TOKEN),
    },
  };
}
