import { useState } from 'react';
import type { ModelSummary, Provider, ProviderSummary } from '@shared/protocol';
import { shortModelName } from '../../lib/models';
import { useWorkspace, workspace } from '../../store';
import { Selector, type SelectorOption } from './Selector';

const SEPARATOR = '\n';

function modelOption(provider: ProviderSummary, model: ModelSummary): SelectorOption<string> {
  return {
    value: `${provider.provider}${SEPARATOR}${model.name}`,
    group: provider.displayName,
    label: shortModelName(model.name),
    title: model.name,
    detail: [
      model.parameterSize,
      model.quantization,
      model.toolsSupported ? 'инструменты' : '',
      model.thinkingSupported ? 'размышления' : '',
    ]
      .filter((trait) => trait !== '')
      .join(' · '),
  };
}

/**
 * Provider and model in one list, the models under their providers. A model of another provider
 * starts a new session, after a confirmation.
 */
export function ModelSelector({ disabled }: { disabled: boolean }) {
  const session = useWorkspace((state) => state.session);
  const providers = useWorkspace((state) => state.providers);
  const models = useWorkspace((state) => state.models);
  const [others, setOthers] = useState<Record<Provider, ModelSummary[]>>({});
  const actions = workspace.getState();
  if (session === null) {
    return null;
  }

  const load = () => {
    void actions.refreshProviders();
    void actions.refreshModels();
    for (const { provider, available } of providers) {
      if (available && provider !== session.provider) {
        window.harness.model.list({ provider }).then(
          (result) => setOthers((known) => ({ ...known, [provider]: result.models })),
          // Without its list a provider offers its default model.
          () => undefined,
        );
      }
    }
  };

  const current = providers.find((item) => item.provider === session.provider);
  const ordered = [
    ...(current === undefined ? [] : [current]),
    ...providers.filter((item) => item !== current),
  ];
  const options = ordered.flatMap((provider): SelectorOption<string>[] => {
    const listed = provider === current ? models : (others[provider.provider] ?? []);
    if (provider.available && listed.length > 0) {
      return listed.map((model) => modelOption(provider, model));
    }
    return [
      {
        value: `${provider.provider}${SEPARATOR}${provider.defaultModel}`,
        group: provider.displayName,
        label: shortModelName(provider.defaultModel),
        title: provider.defaultModel,
        detail: provider.available ? 'по умолчанию' : 'недоступен',
        disabled: !provider.available,
      },
    ];
  });

  return (
    <Selector
      label="Модель"
      align="end"
      display={`${current?.displayName ?? session.provider} · ${shortModelName(session.model)}`}
      tooltip={`Модель: ${session.model}`}
      value={`${session.provider}${SEPARATOR}${session.model}`}
      options={options}
      emptyText="Загрузка моделей…"
      disabled={disabled}
      onOpen={load}
      onSelect={(value) => {
        const [provider = '', model = ''] = value.split(SEPARATOR);
        if (provider === session.provider) {
          void actions.switchModel(model);
        } else {
          actions.requestProviderSwitch(provider, model);
        }
      }}
    />
  );
}
