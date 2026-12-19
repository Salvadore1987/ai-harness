import { AlertTriangle, X } from 'lucide-react';
import { useEffect, useId, useState } from 'react';
import type { BinaryInfo, BinarySource } from '@shared/api';
import { useWorkspace, workspace } from '../store';
import type { SettingsTab } from '../store/workspace';
import { MemorySettings } from './settings/MemorySettings';
import { ProvidersSettings } from './settings/ProvidersSettings';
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
  { id: 'skills', label: 'Skills' },
];

const isAbsolute = (path: string) => /^(\/|[A-Za-z]:[\\/])/.test(path);

/**
 * Settings window (⌘,): «Общие» (binary, startup provider, thinking, theme), «Провайдеры»,
 * «Память» and «Skills».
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
  const ids = { title: useId(), binary: useId(), provider: useId(), theme: useId() };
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
                Провайдер при запуске
              </label>
              <select
                id={ids.provider}
                value={settings.startupProvider ?? ''}
                onChange={(event) =>
                  void workspace.getState().updateSettings({
                    startupProvider: event.target.value === '' ? null : event.target.value,
                  })
                }
                className="rounded-lg border border-border-strong bg-[#1b1b1b] px-2.5 py-2 text-fg outline-none focus:border-muted"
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
              </select>
              <span className="text-[12px] text-muted">
                Первая сессия после запуска приложения начинается с этим провайдером.
              </span>
            </div>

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

            <div className="flex items-center justify-between">
              <label htmlFor={ids.theme}>Тема</label>
              <select
                id={ids.theme}
                value={settings.theme}
                disabled
                title="Светлая тема пока не поддерживается"
                className="rounded-lg border border-border-strong bg-[#1b1b1b] px-2.5 py-1.5 text-subtle"
              >
                <option value="dark">Тёмная</option>
              </select>
            </div>

            <p className="rounded-lg bg-[#1b1b1b] px-3 py-2.5 text-[12.5px] text-subtle">
              Провайдеров и их API-ключи добавляют во вкладке «Провайдеры». Переменные окружения
              вроде <span className="font-mono text-fg-soft">ANTHROPIC_API_KEY</span> тоже работают:
              приложение читает их из login-shell при запуске.
            </p>
          </>
        )}
      </div>
    </div>
  );
}
