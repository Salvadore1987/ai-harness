# Project rules

## Rebuild after every change (mandatory)

After every code change, rebuild whatever the change touched before you report the task done:

| Changed | Rebuild |
|---|---|
| CLI / backend: any `harness-*` Gradle module (`harness-application`, `harness-adapter/*`, `harness-infrastructure`, `harness-bootstrap`) | `./gradlew :harness-bootstrap:nativeCompile` |
| Desktop: `harness-desktop/` | `cd harness-desktop && npm run dist` (packages `dist/mac-arm64/Harness.app` and the `.dmg`; `npm run build` alone is not enough) |
| Both | Both commands: the CLI first, then the desktop |

- The packaged app bundles its own copy of the CLI binary: after a CLI rebuild, `npm run dist` is also needed for the app to pick it up.
- A failed build means the task is not done: fix the failure and build again.
- If you could not run the build, say so in your report.
