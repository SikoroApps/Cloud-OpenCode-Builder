export interface AppBuildApplyInput {
  task: any;
  changedFiles: string[];
  engine: string;
  model: string;
}

export interface AppBuildApplyResult {
  buildId: string;
  runId?: number | null;
  runUrl?: string | null;
  status?: string;
}

export type AppBuildApplier = (input: AppBuildApplyInput) => Promise<AppBuildApplyResult>;

export class AppBuildApplyError extends Error {
  code: string;
  status?: number;

  constructor(code: string, status?: number) {
    super(code);
    this.name = "AppBuildApplyError";
    this.code = code;
    this.status = status;
  }
}

function isAllowedCallbackUrl(raw: string): boolean {
  try {
    const url = new URL(raw);
    if (url.protocol === "https:") return true;
    return url.protocol === "http:" && ["127.0.0.1", "localhost", "::1"].includes(url.hostname);
  } catch {
    return false;
  }
}

/**
 * The GitHub Actions worker has no user OAuth token. It asks the backend to
 * apply the generated files, commit them and dispatch the Android build using
 * the task-scoped callback capability stored with the durable task.
 */
export function createHttpAppBuildApplier(rawFetch: typeof fetch = fetch): AppBuildApplier {
  return async ({ task, changedFiles, engine, model }) => {
    const url = String(task?.callbackUrl || "");
    const token = String(task?.callbackToken || "");
    if (!isAllowedCallbackUrl(url)) throw new AppBuildApplyError("app_build_callback_url_invalid");
    if (!token) throw new AppBuildApplyError("app_build_callback_token_missing");

    let response: Response;
    try {
      response = await rawFetch(url, {
        method: "POST",
        headers: {
          Authorization: `Bearer ${token}`,
          Accept: "application/json",
          "Content-Type": "application/json",
          "User-Agent": "cloud-opencode-worker",
        },
        body: JSON.stringify({ changedFiles, engine, model }),
        signal: AbortSignal.timeout(120_000),
      });
    } catch {
      throw new AppBuildApplyError("app_build_callback_transport_failed");
    }

    let payload: any = {};
    try {
      payload = await response.json();
    } catch {
      payload = {};
    }
    if (!response.ok) {
      const code = typeof payload?.error === "string" ? payload.error : "app_build_callback_failed";
      throw new AppBuildApplyError(code, response.status);
    }
    if (typeof payload?.buildId !== "string" || !payload.buildId) {
      throw new AppBuildApplyError("app_build_callback_invalid_response");
    }
    return {
      buildId: payload.buildId,
      runId: Number.isFinite(Number(payload.runId)) ? Number(payload.runId) : null,
      runUrl: typeof payload.runUrl === "string" ? payload.runUrl : null,
      status: typeof payload.status === "string" ? payload.status : "queued",
    };
  };
}
