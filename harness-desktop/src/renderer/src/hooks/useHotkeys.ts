import { useEffect } from 'react';
import { workspace } from '../store';

const isMac = navigator.userAgent.includes('Macintosh');

/**
 * App-wide shortcuts. Matched by physical key (`event.code`), so they work in any keyboard
 * layout: ⌘N — new session, ⌘K — palette.
 */
export function useHotkeys(): void {
  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      const mod = isMac ? event.metaKey : event.ctrlKey;
      if (!mod || event.altKey || event.shiftKey) {
        return;
      }
      const state = workspace.getState();
      if (state.confirm !== null) {
        return;
      }
      if (event.code === 'KeyN') {
        event.preventDefault();
        state.setPaletteOpen(false);
        void state.newSession();
      } else if (event.code === 'KeyK') {
        event.preventDefault();
        state.setPaletteOpen(!state.paletteOpen);
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, []);
}
