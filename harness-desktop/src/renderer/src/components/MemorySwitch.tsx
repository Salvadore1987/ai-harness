import { chat, useChat, useWorkspace, workspace } from '../store';
import { Switch } from './Switch';

/** Memory switch of the open session (`memory.toggle`), in the header and the «Контекст» tab. */
export function MemorySwitch({ showLabel = true }: { showLabel?: boolean }) {
  const session = useWorkspace((state) => state.session);
  const busy = useWorkspace((state) => state.busy);
  const turnRunning = useChat((state) => state.activeKey !== null);
  if (session === null) {
    return null;
  }
  const enabled = session.memoryEnabled;
  const toggle = async (next: boolean) => {
    try {
      await workspace.getState().setMemory(next);
    } catch (error) {
      chat.getState().notify({
        tone: 'error',
        text: error instanceof Error ? error.message : 'Не удалось переключить память',
      });
    }
  };
  return (
    <Switch
      label="Память"
      showLabel={showLabel}
      checked={enabled}
      disabled={busy || turnRunning}
      title={
        turnRunning
          ? 'Дождитесь конца хода'
          : enabled
            ? 'Модель видит долговременную память и может её менять. Выключить для этой сессии'
            : 'Память выключена в этой сессии. Включить'
      }
      onChange={(next) => void toggle(next)}
    />
  );
}
