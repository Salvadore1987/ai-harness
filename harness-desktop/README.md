# Harness Desktop

Electron client for Harness over `harness serve --stdio` (JSON-RPC 2.0, NDJSON). Plan and
protocol: [docs/desktop-plan.md](../docs/desktop-plan.md), decision:
[ADR-007](../docs/adr/ADR-007-desktop-stdio-json-rpc.md).

```bash
npm install
npm run dev          # binary: Settings (⌘,), then HARNESS_BIN, default ../bin/harness
npm run lint && npm run typecheck && npm test
npm run build        # bundles into out/
```

The harness binary is built with `./gradlew :harness-bootstrap:nativeCompile`.
