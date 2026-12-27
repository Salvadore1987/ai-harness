import { useEffect } from 'react';
import { chat, exporter, workspace } from '../store';

const isMac = navigator.userAgent.includes('Macintosh');

/**
 * App-wide shortcuts. Matched by physical key (`event.code`), so they work in any keyboard
 * layout: ⌘N — new session, ⌘K — palette, ⌘B — right panel, ⌘, — settings, ⌘⇧E — export of the
 * session. Esc closes the panel over the chat, else stops a running turn, unless a dialog, the palette
 * or a menu took it first.
 */
export function useHotkeys(): void {
  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        const state = workspace.getState();
        if (
          !event.defaultPrevented &&
          state.confirm === null &&
          !state.paletteOpen &&
          !state.settingsOpen &&
          exporter.getState().target === null
        ) {
          if (state.overlayOpen) {
            event.preventDefault();
            state.toggleRightPanel();
          } else if (chat.getState().activeKey !== null) {
            event.preventDefault();
            void chat.getState().cancel();
          }
        }
        return;
      }
      const mod = isMac ? event.metaKey : event.ctrlKey;
      if (!mod || event.altKey) {
        return;
      }
      const state = workspace.getState();
      if (state.confirm !== null || exporter.getState().target !== null) {
        return;
      }
      if (event.shiftKey) {
        if (event.code === 'KeyE' && !state.settingsOpen) {
          event.preventDefault();
          state.setPaletteOpen(false);
          exporter.getState().openCurrent();
        }
        return;
      }
      if (event.code === 'Comma') {
        event.preventDefault();
        state.setPaletteOpen(false);
        state.setSettingsOpen(!state.settingsOpen);
        return;
      }
      if (state.settingsOpen) {
        return;
      }
      if (event.code === 'KeyB') {
        event.preventDefault();
        state.toggleRightPanel();
      } else if (event.code === 'Backslash') {
        event.preventDefault();
        state.toggleLeftPanel();
      } else if (event.code === 'KeyN') {
        event.preventDefault();
        state.setPaletteOpen(false);
        void state.newChat();
      } else if (event.code === 'KeyK') {
        event.preventDefault();
        state.setPaletteOpen(!state.paletteOpen);
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, []);
}
