import { useEffect, useId, useState } from 'react';
import { useProviders, useWorkspace } from '../store';
import { SelectBox } from './SelectBox';

/** Models offered for a provider: those of its configuration and those it has installed. */
function useModelChoices(provider: string): string[] {
  const definitions = useProviders((state) => state.definitions);
  const summaries = useWorkspace((state) => state.providers);
  const [listed, setListed] = useState<{ provider: string; names: string[] }>();
  useEffect(() => {
    if (provider === '') {
      return;
    }
    let current = true;
    window.harness.model
      .list({ provider })
      .then(({ models }) => {
        if (current) {
          setListed({ provider, names: models.map((model) => model.name) });
        }
      })
      // An unavailable provider offers only the models of its configuration.
      .catch(() => undefined);
    return () => {
      current = false;
    };
  }, [provider]);
  if (provider === '') {
    return [];
  }
  const names = [
    summaries.find((item) => item.provider === provider)?.defaultModel ?? '',
    ...(definitions.find((item) => item.provider === provider)?.models.map((model) => model.name) ??
      []),
    ...(listed?.provider === provider ? listed.names : []),
  ];
  return [...new Set(names.filter((name) => name !== ''))];
}

/** Provider and model side by side; an empty value is «not chosen». */
export function ProviderModelFields({
  provider,
  model,
  onProvider,
  onModel,
  providerProblems = [],
  modelProblems = [],
}: {
  provider: string;
  model: string;
  onProvider: (provider: string) => void;
  onModel: (model: string) => void;
  /** What is wrong with each, shown under them. */
  providerProblems?: string[];
  modelProblems?: string[];
}) {
  const providers = useWorkspace((state) => state.providers);
  const models = useModelChoices(provider);
  const problemsId = useId();
  const problems = [...providerProblems, ...modelProblems];
  return (
    <div className="flex flex-col gap-1 text-xs text-muted">
      Провайдер и модель
      <div className="flex gap-2">
        <SelectBox
          aria-label="Провайдер"
          value={provider}
          aria-invalid={providerProblems.length > 0}
          aria-describedby={providerProblems.length > 0 ? problemsId : undefined}
          onChange={(event) => onProvider(event.target.value)}
          className="h-8 flex-1 text-[13px]"
        >
          <option value="">не выбран</option>
          {provider !== '' && !providers.some((item) => item.provider === provider) && (
            <option value={provider}>{provider} (не настроен)</option>
          )}
          {providers.map((item) => (
            <option key={item.provider} value={item.provider}>
              {item.displayName}
              {item.available ? '' : ' (недоступен)'}
            </option>
          ))}
        </SelectBox>
        <SelectBox
          aria-label="Модель"
          value={model}
          aria-invalid={modelProblems.length > 0}
          aria-describedby={modelProblems.length > 0 ? problemsId : undefined}
          onChange={(event) => onModel(event.target.value)}
          className="h-8 min-w-0 flex-1 text-[13px]"
        >
          <option value="">не выбрана</option>
          {model !== '' && !models.includes(model) && (
            <option value={model}>{model} (не найдена)</option>
          )}
          {models.map((name) => (
            <option key={name} value={name}>
              {name}
            </option>
          ))}
        </SelectBox>
      </div>
      {problems.length > 0 && (
        <span id={problemsId} className="text-danger">
          {problems.join('; ')}
        </span>
      )}
    </div>
  );
}
