async function main(): Promise<void> {
  const { startCloudServer: start } = await import("./server.ts");
  await start();
}

main().catch((error: unknown) => {
  const message = error instanceof Error ? error.message : "unknown_startup_error";
  console.error(JSON.stringify({ scope: "server", event: "startup_failed", reason: message.slice(0, 200) }));
  process.exit(1);
});
