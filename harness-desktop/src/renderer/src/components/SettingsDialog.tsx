import { AlertTriangle, X } from 'lucide-react';
import { useEffect, useId, useState } from 'react';
import type { BinaryInfo, BinarySource } from '@shared/api';
import { AGENT_PARALLEL } from '@shared/prefs';
import { useWorkspace, workspace } from '../store';
import type { SettingsTab } from '../store/workspace';
import { KnowledgeSettings } from './settings/KnowledgeSettings';
import { MemorySettings } from './settings/MemorySettings';
import { ProvidersSettings } from './settings/ProvidersSettings';
import { SelectBox } from './SelectBox';
import { SkillsSettings } from './settings/SkillsSettings';

const SOURCES: Readonly<Record<BinarySource, string>> = {
  settings: 'из настроек',
  env: 'из HARNESS_BIN',
  bundled: 'встроенный в приложение',
  dev: 'из репозитория',
};

const TABS: readonly { id: SettingsTab; label: string }[] = [
  { id: 'general', label: 'Общие' },
  { id: 'providers', label: 'Провайдеры' },
  { id: 'memory', label: 'Память' },
  { id: 'knowledge', label: 'База знаний' },
  { id: 'skills', label: 'Skills' },
];

const isAbsolute = (path: string) => /^(\/|[A-Za-z]:[\\/])/.test(path);

/**
 * Settings window (⌘,): «Общие» (binary, startup provider, thinking, agents, theme), «Провайдеры»,
 * «Память», «База знаний» and «Skills».
 */
export function SettingsDialog() {
  const open = useWorkspace((state) => state.settingsOpen);
  if (!open) {
    return null;
  }
  return <SettingsForm />;
}

function SettingsForm() {
  const tab = useWorkspace((state) => state.settingsTab);
  const settings = useWorkspace((state) => state.prefs.settings);
  const providers = useWorkspace((state) => state.providers);
  const [binary, setBinary] = useState<BinaryInfo | null>(null);
  const [path, setPath] = useState(settings.harnessBinary ?? '');
  const [pathError, setPathError] = useState<string | null>(null);
  const ids = {
    title: useId(),
    binary: useId(),
    provider: useId(),
    model: useId(),
    parallel: useId(),
    theme: useId(),
  };
  const close = () => workspace.getState().setSettingsOpen(false);

  // Esc closes the settings wherever the focus is: a tab that replaces its content (a saved
  // provider form) leaves the focus on the page. An open confirmation takes Esc first.
  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if (
        event.key === 'Escape' &&
        !event.defaultPrevented &&
        workspace.getState().confirm === null
      ) {
        event.preventDefault();
        workspace.getState().setSettingsOpen(false);
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, []);

  useEffect(() => {
    let cancelled = false;
    void window.harness.binary().then((info) => {
      if (!cancelled) {
        setBinary(info);
      }
    });
    return () => {
      cancelled = true;
    };
  }, [settings.harnessBinary]);

  const saveBinary = async (value: string) => {
    const trimmed = value.trim();
    if (trimmed !== '' && !isAbsolute(trimmed)) {
      setPathError('Нужен абсолютный путь, например /usr/local/bin/harness');
      return;
    }
    setPathError(null);
    const next = trimmed === '' ? null : trimmed;
    if (next !== settings.harnessBinary) {
      await workspace.getState().updateSettings({ harnessBinary: next });
    }
  };

  const browse = async () => {
    const picked = await window.harness.dialog.pickBinary();
    if (picked !== null) {
      setPath(picked);
      await saveBinary(picked);
    }
  };

  return (
    <div
      className="fixed inset-0 z-50 grid place-items-center bg-black/45 p-5"
      onPointerDown={(event) => {
        if (event.target === event.currentTarget) {
          close();
        }
      }}
    >
      <div
        role="dialog"
        aria-modal="true"
        aria-labelledby={ids.title}
        className="flex max-h-full w-full max-w-xl flex-col gap-4 overflow-y-auto rounded-[14px] border border-border-strong bg-raised p-5 shadow-2xl shadow-black/50"
      >
        <div className="flex items-center justify-between">
          <h2 id={ids.title} className="text-base font-semibold">
            Настройки
          </h2>
          <button
            type="button"
            aria-label="Закрыть настройки"
            onClick={close}
            className="grid size-7 place-items-center rounded-md text-muted hover:bg-active hover:text-fg"
          >
            <X size={16} aria-hidden="true" />
          </button>
        </div>

        <div
          role="tablist"
          aria-label="Разделы настроек"
          className="flex gap-1 border-b border-border"
        >
          {TABS.map((item) => (
            <button
              key={item.id}
              type="button"
              role="tab"
              aria-selected={tab === item.id}
              autoFocus={tab !== 'general' && item.id === tab}
              onClick={() => workspace.getState().setSettingsOpen(true, item.id)}
              className={`-mb-px border-b-2 px-3 py-1.5 text-[13px] ${tab === item.id ? 'border-accent text-fg' : 'border-transparent text-muted hover:text-fg'}`}
            >
              {item.label}
            </button>
          ))}
        </div>

        {tab === 'providers' ? (
          <ProvidersSettings />
        ) : tab === 'memory' ? (
          <MemorySettings />
        ) : tab === 'knowledge' ? (
          <KnowledgeSettings />
        ) : tab === 'skills' ? (
          <SkillsSettings />
        ) : (
          <>
            <div className="flex flex-col gap-1.5">
              <label htmlFor={ids.binary} className="text-xs text-subtle">
                Путь к бинарнику harness
              </label>
              <div className="flex gap-2">
                <input
                  id={ids.binary}
                  autoFocus
                  value={path}
                  spellCheck={false}
                  placeholder={binary?.path ?? 'по умолчанию'}
                  onChange={(event) => setPath(event.target.value)}
                  onBlur={() => void saveBinary(path)}
                  onKeyDown={(event) => {
                    if (event.key === 'Enter') {
                      event.preventDefault();
                      void saveBinary(path);
                    }
                  }}
                  aria-invalid={pathError !== null}
                  aria-describedby={`${ids.binary}-hint`}
                  className="min-w-0 flex-1 rounded-lg border border-border-strong bg-[#1b1b1b] px-2.5 py-2 font-mono text-[12.5px] text-fg outline-none focus:border-muted"
                />
                <button
                  type="button"
                  onClick={() => void browse()}
                  className="h-9 flex-none rounded-lg border border-border-strong px-3 text-[13px] hover:bg-active"
                >
                  Обзор
                </button>
              </div>
              <div id={`${ids.binary}-hint`} className="flex flex-col gap-1 text-[12px] text-muted">
                {pathError !== null ? (
                  <span className="text-danger">{pathError}</span>
                ) : (
                  binary !== null && (
                    <span className="break-all">
                      Сейчас: <span className="font-mono text-subtle">{binary.path}</span> (
                      {SOURCES[binary.source]})
                    </span>
                  )
                )}
                {binary !== null && !binary.exists && (
                  <span className="flex items-center gap-1.5 text-accent">
                    <AlertTriangle size={13} aria-hidden="true" />
                    Файл не найден
                  </span>
                )}
                <span>
                  Пустое поле — HARNESS_BIN или встроенный бинарник. Смена перезапускает harness.
                </span>
              </div>
            </div>

            <div className="flex flex-col gap-1.5">
              <label htmlFor={ids.provider} className="text-xs text-subtle">
                Провайдер по умолчанию
              </label>
              <SelectBox
                id={ids.provider}
                value={settings.startupProvider ?? ''}
                onChange={(event) =>
                  void workspace.getState().updateSettings({
                    startupProvider: event.target.value === '' ? null : event.target.value,
                    defaultModel: null,
                  })
                }
                className="py-2 text-fg"
              >
                <option value="">как в конфигурации harness</option>
                {providers.map((summary) => (
                  <option key={summary.provider} value={summary.provider}>
                    {summary.displayName} ({summary.provider})
                    {summary.available ? '' : ', недоступен'}
                  </option>
                ))}
                {settings.startupProvider !== null &&
                  !providers.some((item) => item.provider === settings.startupProvider) && (
                    <option value={settings.startupProvider}>
                      {settings.startupProvider} (не настроен)
                    </option>
                  )}
              </SelectBox>
            </div>

            <DefaultModel
              key={settings.startupProvider ?? ''}
              id={ids.model}
              provider={settings.startupProvider}
              model={settings.defaultModel}
            />

            <label className="flex items-center gap-2.5">
              <input
                type="checkbox"
                checked={settings.showThinking}
                onChange={(event) =>
                  void workspace.getState().updateSettings({ showThinking: event.target.checked })
                }
                className="size-4 accent-[#e5a65a]"
              />
              Показывать размышления модели
            </label>

            <label className="flex items-start gap-2.5">
              <input
                type="checkbox"
                checked={settings.agentAutostart}
                onChange={(event) =>
                  void workspace.getState().updateSettings({ agentAutostart: event.target.checked })
                }
                className="mt-0.5 size-4 accent-[#e5a65a]"
              />
              <span>
                Автозапуск агентов
                <span className="block text-[12px] text-muted">
                  В новых сессиях агенты, которых выбрала модель, стартуют без вопроса.
                </span>
              </span>
            </label>

            <div className="flex items-center justify-between gap-4">
              <label htmlFor={ids.parallel}>
                Агентов одновременно
                <span className="block text-[12px] text-muted">
                  Для локальной Ollama нет смысла ставить больше её OLLAMA_NUM_PARALLEL.
                </span>
              </label>
              <SelectBox
                id={ids.parallel}
                value={settings.agentParallel}
                onChange={(event) =>
                  void workspace
                    .getState()
                    .updateSettings({ agentParallel: Number(event.target.value) })
                }
                className="py-1.5"
              >
                {Array.from({ length: AGENT_PARALLEL.max }, (_, index) => (
                  <option key={index} value={index + AGENT_PARALLEL.min}>
                    {index + AGENT_PARALLEL.min}
                  </option>
                ))}
              </SelectBox>
            </div>

            <div className="flex items-center justify-between">
              <label htmlFor={ids.theme}>Тема</label>
              <SelectBox
                id={ids.theme}
                value={settings.theme}
                disabled
                title="Светлая тема пока не поддерживается"
                className="py-1.5 text-subtle"
              >
                <option value="dark">Тёмная</option>
              </SelectBox>
            </div>
          </>
        )}
      </div>
    </div>
  );
}

interface DefaultModelProps {
  id: string;
  provider: string | null;
  model: string | null;
}

/** The model new sessions start with: one of the models of the default provider. Keyed by it. */
function DefaultModel({ id, provider, model }: DefaultModelProps) {
  const [models, setModels] = useState<readonly string[] | null>(null);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    let current = true;
    if (provider !== null) {
      workspace
        .getState()
        .providerModels(provider)
        .then(
          (names) => current && setModels(names),
          () => current && setFailed(true),
        );
    }
    return () => {
      current = false;
    };
  }, [provider]);

  return (
    <div className="flex flex-col gap-1.5">
      <label htmlFor={id} className="text-xs text-subtle">
        Модель по умолчанию
      </label>
      <SelectBox
        id={id}
        value={model ?? ''}
        disabled={provider === null}
        onChange={(event) =>
          void workspace
            .getState()
            .updateSettings({ defaultModel: event.target.value === '' ? null : event.target.value })
        }
        className="py-2 text-fg"
      >
        <option value="">по умолчанию у провайдера</option>
        {models?.map((name) => (
          <option key={name} value={name}>
            {name}
          </option>
        ))}
        {model !== null && models !== null && !models.includes(model) && (
          <option value={model}>{model} (не найдена)</option>
        )}
      </SelectBox>
      <span className="text-[12px] text-muted">
        {provider === null
          ? 'Сначала выберите провайдера по умолчанию.'
          : failed
            ? 'Не удалось получить список моделей провайдера.'
            : models === null
              ? 'Загрузка моделей…'
              : 'Новые чаты и сессии начинаются с этим провайдером и моделью.'}
      </span>
    </div>
  );
}
