import type { HarnessApi } from '../shared/api';

declare global {
  interface Window {
    readonly harness: HarnessApi;
  }
}

export {};
