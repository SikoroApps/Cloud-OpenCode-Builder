export interface DispatchResult {
  ok: boolean;
  status?: number;
  skipped?: "not_configured" | "invalid_repo";
}

export interface DispatchOptions {
  /** A user OAuth token can dispatch the public worker repository without a server-wide secret. */
  token?: string;
}

/**
 * Asks the GitHub Actions worker to pick up a task immediately. The scheduled
 * workflow remains the fallback when dispatch is not configured or fails.
 */
export async function dispatchCloudTask(taskId: string, options: DispatchOptions = {}): Promise<DispatchResult> {
  const token = options.token || process.env.CLOUD_WORKER_DISPATCH_TOKEN || "";
  const repo = process.env.CLOUD_WORKER_REPO || "";
  if (!token || !repo) return { ok: false, skipped: "not_configured" };
  if (!/^[A-Za-z0-9_.-]+\/[A-Za-z0-9_.-]+$/.test(repo)) return { ok: false, skipped: "invalid_repo" };

  try {
    const response = await fetch(`https://api.github.com/repos/${repo}/dispatches`, {
      method: "POST",
      headers: {
        authorization: `Bearer ${token}`,
        accept: "application/vnd.github+json",
        "content-type": "application/json",
        "user-agent": "sikoro-cloud-opencode",
      },
      body: JSON.stringify({ event_type: "cloud-task", client_payload: { taskId } }),
      signal: AbortSignal.timeout(5_000),
    });
    if (response.status === 204) return { ok: true, status: 204 };
    console.error(JSON.stringify({ scope: "worker-dispatch", event: "rejected", status: response.status }));
    return { ok: false, status: response.status };
  } catch (error) {
    console.error(
      JSON.stringify({ scope: "worker-dispatch", event: "error", message: String(error).slice(0, 200) }),
    );
    return { ok: false };
  }
}
