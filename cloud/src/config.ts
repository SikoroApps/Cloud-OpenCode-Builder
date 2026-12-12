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
  openCodeBaseUrlSet: boolean;
  database: {
    backend: "turso" | "sqlite";
    tursoUrlSet: boolean;
    tursoAuthTokenSet: boolean;
    tursoLoopback: boolean;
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

export const GITHUB_OAUTH_CALLBACK_PATH = "/api/github/oauth/callback";
const LOOPBACK_HOSTS = new Set(["127.0.0.1", "localhost", "::1", "[::1]"]);

function envValue(name: string): string {
  return (process.env[name] || "").trim();
}

function normalizeBaseUrl(value: string): string {
  return value.replace(/\/+$/, "");
}

/**
 * Render injects RENDER_EXTERNAL_URL for every web service. Deriving the
 * public base URL from it removes a common deployment failure: forgetting to
 * set CLOUD_BASE_URL (or setting it with a different host than the OAuth
 * callback). An explicit CLOUD_BASE_URL still wins for custom domains.
 */
function publicBaseUrl(): string {
  const explicit = envValue("CLOUD_BASE_URL");
  if (explicit) return normalizeBaseUrl(explicit);
  const external = envValue("RENDER_EXTERNAL_URL");
  if (external) return normalizeBaseUrl(external);
  const hostname = envValue("RENDER_EXTERNAL_HOSTNAME");
  if (hostname) return `https://${hostname}`;
  return DEFAULTS.baseUrl;
}

function isLoopbackUrl(value: string): boolean {
  try {
    return LOOPBACK_HOSTS.has(new URL(value).hostname.toLowerCase());
  } catch {
    return false;
  }
}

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
  const baseUrl = publicBaseUrl();
  const openCodeBaseUrlRaw = envValue("OPENCODE_BASE_URL");
  const openCodeBaseUrl = openCodeBaseUrlRaw || DEFAULTS.openCodeBaseUrl;
  // OpenCode Zen accepts OPENCODE_ZEN_API_KEY as an alias for OPENCODE_API_KEY.
  const openCodeApiKey = envValue("OPENCODE_API_KEY") || envValue("OPENCODE_ZEN_API_KEY") || DEFAULTS.openCodeApiKey;
  const openRouterApiKey = envValue("OPENROUTER_API_KEY") || DEFAULTS.openRouterApiKey;
  const codingEngineRaw = (process.env.CODING_ENGINE || "auto").toLowerCase();
  const codingEngine = codingEngineRaw === "opencode" || codingEngineRaw === "ai" ? codingEngineRaw : "auto";
  const workerEnabled = (process.env.CLOUD_WORKER_ENABLED ?? (process.env.NODE_ENV === "production" ? "1" : "0")) !== "0";
  const explicitRedirectUri = envValue("GITHUB_OAUTH_REDIRECT_URI");
  const redirectUri = explicitRedirectUri || (
    baseUrl.startsWith("https://") ? new URL(GITHUB_OAUTH_CALLBACK_PATH, baseUrl).toString() : ""
  );
  const tursoDatabaseUrl = envValue("TURSO_DATABASE_URL");
  const tursoAuthToken = envValue("TURSO_AUTH_TOKEN");
  const tursoLoopback = tursoDatabaseUrl ? isLoopbackUrl(tursoDatabaseUrl) : false;
  if (tursoDatabaseUrl) {
    let parsed: URL;
    try {
      parsed = new URL(tursoDatabaseUrl);
    } catch {
      throw new Error("TURSO_DATABASE_URL must be an absolute URL");
    }
    if (!parsed.hostname) throw new Error("TURSO_DATABASE_URL must be an absolute URL");
    const protocol = parsed.protocol;
    const allowedProtocol = protocol === "libsql:" || protocol === "turso:" || protocol === "https:" ||
      (protocol === "http:" && tursoLoopback);
    if (!allowedProtocol) {
      throw new Error("TURSO_DATABASE_URL must use libsql://, https://, or a loopback http:// URL");
    }
  }
  if (tursoDatabaseUrl && !tursoAuthToken && !tursoLoopback) {
    throw new Error("TURSO_AUTH_TOKEN is required for remote Turso databases");
  }
  if (redirectUri && !/^https:\/\//.test(redirectUri)) {
    throw new Error("GITHUB_OAUTH_REDIRECT_URI must use https");
  }
  const github: GithubConfig = {
    clientId: envValue("GITHUB_CLIENT_ID"),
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
    openCodeBaseUrlSet: Boolean(openCodeBaseUrlRaw),
    database: {
      backend: tursoDatabaseUrl ? "turso" : "sqlite",
      tursoUrlSet: Boolean(tursoDatabaseUrl),
      tursoAuthTokenSet: Boolean(tursoAuthToken),
      tursoLoopback,
      sqlitePath: process.env.CLOUD_DB_PATH || "cloud-opencode-backend.sqlite",
    },
    workerDispatch: {
      repo: process.env.CLOUD_WORKER_REPO || "",
      tokenSet: Boolean(process.env.CLOUD_WORKER_DISPATCH_TOKEN),
    },
  };
}
