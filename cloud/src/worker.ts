import { randomUUID } from "node:crypto";
import {
  cancelRunningCloudTask,
  claimNextCloudTask,
  completeCloudTask,
  failCloudTask,
  heartbeatCloudTask,
  isCloudTaskCancellationRequested,
  reclaimExpiredCloudTaskLeases,
  requeueCloudTask,
  setCloudTaskProgress,
} from "./db.ts";
import type { TaskExecutor } from "./task-executor.ts";

export interface TaskWorkerOptions {
  workerId?: string;
  pollIntervalMs?: number;
  leaseMs?: number;
  now?: () => number;
  logger?: (event: Record<string, unknown>) => void;
  maxBackoffMs?: number;
}

export interface TaskWorker {
  start(): void;
  stop(): Promise<void>;
  /** Claims and executes at most one task. Returns true when a task was handled. */
  runOnce(): Promise<boolean>;
}

function safeMessage(error: unknown): string {
  if (error instanceof Error) return `${error.name}: ${error.message}`.slice(0, 500);
  return String(error).slice(0, 500);
}

function sleep(ms: number): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

/**
 * Durable background worker. Tasks are claimed from the database with a lease,
 * so a worker crash is recovered by the lease reclaimer instead of losing work.
 * One worker executes one task at a time to bound resource usage.
 */
export function createTaskWorker(executor: TaskExecutor, options: TaskWorkerOptions = {}): TaskWorker {
  const workerId = options.workerId ?? `worker-${process.pid}-${randomUUID().slice(0, 8)}`;
  const pollIntervalMs = Math.max(50, options.pollIntervalMs ?? 2_000);
  const leaseMs = Math.max(1_000, options.leaseMs ?? 30_000);
  const heartbeatMs = Math.max(250, Math.floor(leaseMs / 3));
  const maxBackoffMs = Math.max(100, options.maxBackoffMs ?? 60_000);
  const now = options.now ?? (() => Date.now());
  const logger = options.logger ?? ((event) => console.log(JSON.stringify({ scope: "task-worker", ...event })));

  let stopped = false;
  let loopPromise: Promise<void> | null = null;
  let reclaimTimer: ReturnType<typeof setInterval> | null = null;
  const active = new Map<string, AbortController>();

  function reclaim(): void {
    try {
      const outcome = reclaimExpiredCloudTaskLeases(now());
      if (outcome.requeued || outcome.failed) logger({ event: "lease_reclaimed", ...outcome });
    } catch (error) {
      logger({ event: "lease_reclaim_failed", error: safeMessage(error) });
    }
  }

  async function runOnce(): Promise<boolean> {
    const claimed = claimNextCloudTask(workerId, now(), leaseMs);
    if (!claimed) return false;
    const taskId = String(claimed.id);
    const controller = new AbortController();
    active.set(taskId, controller);

    const heartbeat = setInterval(() => {
      try {
        const alive = heartbeatCloudTask(taskId, workerId, now(), leaseMs);
        if (!alive) controller.abort();
        else if (isCloudTaskCancellationRequested(taskId)) controller.abort();
      } catch (error) {
        logger({ event: "heartbeat_failed", taskId, error: safeMessage(error) });
      }
    }, heartbeatMs);

    logger({ event: "task_started", taskId, workerId, attempt: Number(claimed.attempts), kind: String(claimed.kind ?? "develop") });

    try {
      const outcome = await executor.execute(claimed, {
        signal: controller.signal,
        updateProgress: (progress: number) => {
          try {
            setCloudTaskProgress(taskId, workerId, progress, now());
          } catch (error) {
            logger({ event: "progress_update_failed", taskId, error: safeMessage(error) });
          }
        },
      });

      if (controller.signal.aborted || isCloudTaskCancellationRequested(taskId)) {
        cancelRunningCloudTask(taskId, workerId, now());
        logger({ event: "task_cancelled", taskId });
        return true;
      }
      const completed = completeCloudTask(taskId, workerId, outcome.result, now());
      logger({ event: completed ? "task_succeeded" : "task_completion_lost_lease", taskId });
      return true;
    } catch (error) {
      if (controller.signal.aborted || isCloudTaskCancellationRequested(taskId)) {
        cancelRunningCloudTask(taskId, workerId, now());
        logger({ event: "task_cancelled", taskId });
        return true;
      }
      const attempts = Number(claimed.attempts);
      const maxAttempts = Number(claimed.maxAttempts);
      const message = safeMessage(error);
      if (attempts < maxAttempts) {
        const delay = Math.min(maxBackoffMs, 1_000 * 2 ** Math.max(0, attempts - 1));
        requeueCloudTask(taskId, workerId, message, now(), now() + delay);
        logger({ event: "task_retry_scheduled", taskId, attempt: attempts, maxAttempts, delayMs: delay, error: message });
      } else {
        failCloudTask(taskId, workerId, message, now());
        logger({ event: "task_failed", taskId, attempt: attempts, maxAttempts, error: message });
      }
      return true;
    } finally {
      clearInterval(heartbeat);
      active.delete(taskId);
    }
  }

  return {
    start(): void {
      if (loopPromise) return;
      reclaim();
      reclaimTimer = setInterval(reclaim, Math.max(leaseMs, 10_000));
      loopPromise = (async () => {
        while (!stopped) {
          let handled = false;
          try {
            handled = await runOnce();
          } catch (error) {
            logger({ event: "worker_loop_error", error: safeMessage(error) });
          }
          if (!handled && !stopped) await sleep(pollIntervalMs);
        }
      })();
    },

    async stop(): Promise<void> {
      stopped = true;
      if (reclaimTimer) clearInterval(reclaimTimer);
      reclaimTimer = null;
      for (const controller of active.values()) controller.abort();
      if (loopPromise) await loopPromise.catch(() => undefined);
      loopPromise = null;
    },

    runOnce,
  };
}
