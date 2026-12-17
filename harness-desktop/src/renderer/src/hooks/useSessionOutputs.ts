import { useMemo } from 'react';
import { sessionOutputs, type SessionOutput } from '../lib/outputs';
import { useChat, useWorkspace } from '../store';

/** Files written in the current session, the most recently touched first. */
export function useSessionOutputs(): SessionOutput[] {
  const entries = useChat((state) => state.entries);
  const cwd = useWorkspace((state) => state.session?.cwd ?? state.prefs.activeProject ?? '');
  return useMemo(() => sessionOutputs(entries, cwd), [entries, cwd]);
}
