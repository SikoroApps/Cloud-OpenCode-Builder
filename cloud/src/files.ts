import { runAiFallback } from "./ai.ts";

export interface AiFileOperation {
  path: string;
  content: string;
}

export interface AiFilePlan {
  model: string;
  operations: AiFileOperation[];
}

export type AiFilePlanner = (input: { instruction: string; files: { path: string; content: string }[] }) => Promise<AiFilePlan>;

const ALLOWED_EXTENSIONS = [
  ".kt", ".kts", ".xml", ".gradle", ".properties", ".md", ".json", ".gitignore", ".txt", ".yml", ".yaml",
  ".html", ".htm", ".css", ".js", ".mjs", ".cjs", ".svg", ".webmanifest",
];
const MAX_FILE_BYTES = 200_000;

const PROTECTED_FILE_PATHS = new Set([
  ".env",
  "gradle.properties",
  "app/gradle.properties",
  "local.properties",
  "keystore.properties",
  "app/keystore.properties",
  "secrets.properties",
  "google-services.json",
  "app/google-services.json",
]);

const SENSITIVE_CONTENT_PATTERNS = [
  /\bgh[pousr]_[A-Za-z0-9]{20,}/,
  /\bgithub_pat_[A-Za-z0-9_]{20,}/,
  /-----BEGIN (?:RSA |EC |OPENSSH |DSA )?PRIVATE KEY-----/,
];

export function isProtectedFilePath(path: string): boolean {
  const lower = path.toLowerCase();
  if (PROTECTED_FILE_PATHS.has(lower)) return true;
  if (lower.startsWith(".env.") || lower.startsWith(".git/") || lower.startsWith(".github/")) return true;
  return lower.endsWith(".jks") || lower.endsWith(".keystore") || lower.endsWith(".pem") || lower.endsWith(".p12");
}

export function validateFilePath(rawPath: string): string {
  const path = String(rawPath || "").trim().replace(/^\/+/, "");
  if (!path || path.includes("..") || path.includes("\\") || path.length > 300) {
    throw new Error("invalid_file_path");
  }
  if (isProtectedFilePath(path)) throw new Error("protected_file_path");
  const segments = path.split("/");
  if (segments.some((segment) => !segment || segment.startsWith(".") && segment !== ".gitignore")) {
    throw new Error("invalid_file_path");
  }
  const lower = path.toLowerCase();
  if (lower !== ".gitignore" && !ALLOWED_EXTENSIONS.some((extension) => lower.endsWith(extension))) {
    throw new Error("unsupported_file_type");
  }
  return path;
}

export function validateFileContent(content: string): string {
  if (typeof content !== "string" || Buffer.byteLength(content, "utf8") > MAX_FILE_BYTES) {
    throw new Error("invalid_file_content");
  }
  if (SENSITIVE_CONTENT_PATTERNS.some((pattern) => pattern.test(content))) {
    throw new Error("sensitive_content_rejected");
  }
  return content;
}

export function parseAiFilePlan(raw: string): AiFileOperation[] {
  const withoutFences = raw.replace(/^```(?:json)?\s*/i, "").replace(/\s*```$/, "");
  const start = withoutFences.indexOf("{");
  const end = withoutFences.lastIndexOf("}");
  if (start < 0 || end <= start) throw new Error("invalid_ai_file_plan");
  const parsed = JSON.parse(withoutFences.slice(start, end + 1)) as any;
  const operations = Array.isArray(parsed?.operations) ? parsed.operations : [];
  if (!operations.length) throw new Error("invalid_ai_file_plan");
  return operations.map((operation: any) => ({
    path: validateFilePath(String(operation?.path || "")),
    content: validateFileContent(String(operation?.content ?? "")),
  }));
}

export function createDefaultAiFilePlanner(): AiFilePlanner {
  return async ({ instruction, files }) => {
    const fileSummary = files.map((file) => `${file.path}\n${file.content}`).join("\n\n---\n\n");
    const prompt = [
      "You edit Android project files. Return ONLY a JSON object of the form",
      '{"operations":[{"path":"app/src/main/...","content":"full file contents"}]}.',
      "Do not include commentary or markdown.",
      "Current files:",
      fileSummary || "(none)",
      "Instruction:",
      instruction,
    ].join("\n");
    const result = await runAiFallback({
      messages: [
        { role: "system", content: "You are a precise JSON-only project file editor." },
        { role: "user", content: prompt },
      ],
      maxAttempts: 4,
      attemptTimeoutMs: 120_000,
      maxTokens: 8192,
    });
    return { model: result.model, operations: parseAiFilePlan(result.content) };
  };
}
