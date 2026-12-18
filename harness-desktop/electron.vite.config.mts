import { resolve } from 'node:path';
import tailwindcss from '@tailwindcss/vite';
import react from '@vitejs/plugin-react';
import { defineConfig } from 'electron-vite';
import type { Plugin } from 'vite';
import { PRODUCTION_CSP } from './src/shared/csp';

/**
 * The packaged renderer is loaded from file://, where response headers cannot be set,
 * so the strict policy goes into a meta tag at build time. In dev the main process sets
 * a relaxed policy as a header instead (Vite injects inline scripts and uses a websocket).
 */
function contentSecurityPolicy(): Plugin {
  return {
    name: 'harness-csp',
    apply: 'build',
    transformIndexHtml: () => [
      {
        tag: 'meta',
        attrs: { 'http-equiv': 'Content-Security-Policy', content: PRODUCTION_CSP },
        injectTo: 'head-prepend',
      },
    ],
  };
}

export default defineConfig({
  main: {},
  preload: {
    build: {
      rolldownOptions: {
        input: {
          index: resolve(import.meta.dirname, 'src/preload/index.ts'),
          print: resolve(import.meta.dirname, 'src/preload/print.ts'),
        },
      },
    },
  },
  renderer: {
    build: {
      rolldownOptions: {
        input: {
          index: resolve(import.meta.dirname, 'src/renderer/index.html'),
          print: resolve(import.meta.dirname, 'src/renderer/print.html'),
        },
      },
    },
    resolve: {
      alias: { '@shared': resolve(import.meta.dirname, 'src/shared') },
    },
    plugins: [react(), tailwindcss(), contentSecurityPolicy()],
  },
});
