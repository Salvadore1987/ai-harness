// Fails `npm run dist` early when the native harness binary has not been built:
// electron-builder would otherwise package an app that cannot start its backend.
import { accessSync, constants } from 'node:fs';
import { resolve } from 'node:path';

const binary = resolve(
  import.meta.dirname,
  '../../harness-bootstrap/build/native/nativeCompile/harness',
);
try {
  accessSync(binary, constants.X_OK);
} catch {
  console.error(`Native harness binary not found at ${binary}.`);
  console.error('Build it first: ./gradlew :harness-bootstrap:nativeCompile');
  process.exit(1);
}
