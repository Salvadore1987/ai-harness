import { create } from 'zustand';
import type { HarnessStatus } from '@shared/protocol';

interface ConnectionStore {
  status: HarnessStatus;
  setStatus: (status: HarnessStatus) => void;
  /** Loads the current status and follows its changes; returns the unsubscribe function. */
  connect: () => () => void;
}

export const useConnection = create<ConnectionStore>()((set) => ({
  status: { state: 'starting' },
  setStatus: (status) => set({ status }),
  connect: () => {
    const unsubscribe = window.harness.onStatus((status) => set({ status }));
    void window.harness.status().then((status) => set({ status }));
    return unsubscribe;
  },
}));
