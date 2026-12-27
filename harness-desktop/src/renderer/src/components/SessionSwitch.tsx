import { chat, useChat, useWorkspace, workspace } from '../store';
import { PanelRow } from './panel/PanelCard';
import { Switch } from './Switch';

interface ContextSwitchProps {
  /** Tokens it takes in the context; a switched off part says so instead. */
  detail: string;
  color: string;
}

/** Memory switch of the open session (`memory.toggle`), in the «Контекст» tab. */
export function MemorySwitch({ detail, color }: ContextSwitchProps) {
  const enabled = useWorkspace((state) => state.session?.memoryEnabled);
  return (
    <SessionSwitch
      label="Память"
      detail={enabled === true ? detail : 'Выключена'}
      color={color}
      enabled={enabled}
      onTitle="Модель видит долговременную память и может её менять. Выключить для этой сессии"
      offTitle="Память выключена в этой сессии. Включить"
      onChange={(next) => workspace.getState().setMemory(next)}
    />
  );
}

/** Knowledge base switch of the open session (`knowledge.toggle`), in the same places. */
export function KnowledgeSwitch({ detail, color }: ContextSwitchProps) {
  const enabled = useWorkspace((state) => state.session?.knowledgeEnabled);
  return (
    <SessionSwitch
      label="База знаний"
      detail={enabled === true ? detail : 'Выключена'}
      color={color}
      enabled={enabled}
      onTitle="Модель ищет в базе знаний. Выключить для этой сессии"
      offTitle="База знаний выключена в этой сессии. Включить"
      onChange={(next) => workspace.getState().setKnowledge(next)}
    />
  );
}

/** Whether agents the model chose start without a question (`agent.autostart.toggle`). */
export function AgentAutostartSwitch() {
  return (
    <SessionSwitch
      label="Автозапуск агентов"
      detail="Стартуют без вопроса"
      enabled={useWorkspace((state) => state.session?.agentAutostart)}
      onTitle="Агенты, выбранные моделью, стартуют без вопроса. Выключить для этой сессии"
      offTitle="Об агенте, выбранном моделью, спрашивают. Включить автозапуск в этой сессии"
      onChange={(next) => workspace.getState().setAgentAutostart(next)}
    />
  );
}

interface SessionSwitchProps {
  label: string;
  detail: string;
  color?: string;
  /** `undefined` without an open session: nothing is shown. */
  enabled: boolean | undefined;
  onTitle: string;
  offTitle: string;
  onChange: (enabled: boolean) => Promise<void>;
}

function SessionSwitch({
  label,
  detail,
  color,
  enabled,
  onTitle,
  offTitle,
  onChange,
}: SessionSwitchProps) {
  const busy = useWorkspace((state) => state.busy);
  const turnRunning = useChat((state) => state.activeKey !== null);
  if (enabled === undefined) {
    return null;
  }
  const toggle = async (next: boolean) => {
    try {
      await onChange(next);
    } catch (error) {
      chat.getState().notify({
        tone: 'error',
        text: error instanceof Error ? error.message : `Не удалось переключить: ${label}`,
      });
    }
  };
  return (
    <PanelRow title={label} detail={detail} color={color}>
      <Switch
        label={label}
        checked={enabled}
        disabled={busy || turnRunning}
        title={turnRunning ? 'Дождитесь конца хода' : enabled ? onTitle : offTitle}
        onChange={(next) => void toggle(next)}
      />
    </PanelRow>
  );
}
