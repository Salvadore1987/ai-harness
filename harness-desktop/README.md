# Harness Desktop

Electron client for Harness over `harness serve --stdio` (JSON-RPC 2.0, NDJSON). Plan and
protocol: [docs/desktop-plan.md](../docs/desktop-plan.md), decision:
[ADR-007](../docs/adr/ADR-007-desktop-stdio-json-rpc.md).

```bash
npm install
npm run dev          # binary: Settings (⌘,), then HARNESS_BIN, default ../bin/harness
npm run lint && npm run typecheck && npm test
npm run build        # bundles into out/
npm run e2e          # Playwright e2e: built app + native harness + fake Ollama
npm run dist         # dmg with the native harness inside: dist/
```

The harness binary is built with `./gradlew :harness-bootstrap:nativeCompile`; `e2e` and `dist`
need it. User guide, e2e and packaging details: [docs/desktop.md](../docs/desktop.md).
