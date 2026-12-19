import type {
  ProviderDefinition,
  ProviderDraft,
  ProviderKind,
  ProviderModel,
  ProviderPreset,
} from '@shared/protocol';

/** Provider id as the harness accepts it: lowercase letters, digits and `-`, up to 32. */
export const PROVIDER_ID = /^[a-z0-9][a-z0-9-]{0,31}$/;

const KINDS: Readonly<Record<ProviderKind, string>> = {
  ollama: 'Ollama',
  anthropic: 'Anthropic',
  'openai-compatible': 'OpenAI-совместимый',
  'claude-code': 'Claude Code',
};

export function kindLabel(kind: ProviderKind): string {
  return KINDS[kind];
}

/** Values of the provider form, as the user typed them; empty fields follow the preset. */
export interface ProviderForm {
  mode: 'create' | 'update';
  preset: string;
  provider: string;
  displayName: string;
  /** Empty keeps the stored key on `update`. */
  apiKey: string;
  baseUrl: string;
  defaultModel: string;
  /** One model a line: `имя [контекст] [reasoning]`. */
  models: string;
  /** One header a line: `Имя: значение`. */
  headers: string;
  fallbackContextLength: string;
}

/** A new provider from a preset; the preset id, or the first free `id-N`, is suggested. */
export function newProviderForm(preset: ProviderPreset, taken: readonly string[]): ProviderForm {
  let provider = preset.id;
  for (let index = 2; taken.includes(provider); index++) {
    provider = `${preset.id}-${String(index)}`;
  }
  return {
    mode: 'create',
    preset: preset.id,
    provider,
    displayName: '',
    apiKey: '',
    baseUrl: '',
    defaultModel: '',
    models: '',
    headers: '',
    fallbackContextLength: '',
  };
}

/** Editing a stored provider starts from what the user set, not from the preset's values. */
export function editProviderForm(definition: ProviderDefinition): ProviderForm {
  const overrides = definition.overrides;
  return {
    mode: 'update',
    preset: definition.preset ?? '',
    provider: definition.provider,
    displayName: overrides?.displayName ?? '',
    apiKey: '',
    baseUrl: overrides?.baseUrl ?? '',
    defaultModel: overrides?.defaultModel ?? '',
    models: formatModels(overrides?.models ?? []),
    headers: Object.entries(definition.headers)
      .map(([name, value]) => `${name}: ${value}`)
      .join('\n'),
    fallbackContextLength:
      definition.fallbackContextLength === null ? '' : String(definition.fallbackContextLength),
  };
}

export function formatModels(models: readonly ProviderModel[]): string {
  return models
    .map((model) =>
      [model.name, model.contextLength ?? '', model.reasoning ? 'reasoning' : '']
        .filter((part) => part !== '')
        .join(' '),
    )
    .join('\n');
}

export type Parsed<T> = { ok: true; value: T } | { ok: false; error: string };

/** Reads `имя [контекст] [reasoning]` lines; empty lines are skipped. */
export function parseModels(text: string): Parsed<ProviderModel[]> {
  const models: ProviderModel[] = [];
  for (const line of lines(text)) {
    const [name = '', ...rest] = line.split(/\s+/);
    let contextLength: number | null = null;
    let reasoning = false;
    for (const part of rest) {
      if (part.toLowerCase() === 'reasoning') {
        reasoning = true;
      } else if (/^\d+$/.test(part) && contextLength === null) {
        contextLength = Number(part);
      } else {
        return { ok: false, error: `Модель «${line}»: ожидается «имя [контекст] [reasoning]»` };
      }
    }
    models.push({ name, contextLength, reasoning });
  }
  return { ok: true, value: models };
}

/** Reads `Имя: значение` lines; empty lines are skipped. */
export function parseHeaders(text: string): Parsed<Record<string, string>> {
  const headers: Record<string, string> = {};
  for (const line of lines(text)) {
    const colon = line.indexOf(':');
    const name = colon < 0 ? '' : line.slice(0, colon).trim();
    if (name === '' || /\s/.test(name)) {
      return { ok: false, error: `Заголовок «${line}»: ожидается «Имя: значение»` };
    }
    headers[name] = line.slice(colon + 1).trim();
  }
  return { ok: true, value: headers };
}

/** Checks the form and builds the draft the harness takes; the harness checks the rest. */
export function toProviderDraft(form: ProviderForm): Parsed<ProviderDraft> {
  const provider = form.provider.trim();
  if (!PROVIDER_ID.test(provider)) {
    return {
      ok: false,
      error: 'Идентификатор: строчные латинские буквы, цифры и «-», до 32 символов',
    };
  }
  const models = parseModels(form.models);
  if (!models.ok) {
    return models;
  }
  const headers = parseHeaders(form.headers);
  if (!headers.ok) {
    return headers;
  }
  const fallback = form.fallbackContextLength.trim();
  if (fallback !== '' && !/^[1-9]\d*$/.test(fallback)) {
    return { ok: false, error: 'Контекст по умолчанию — целое число токенов' };
  }
  return {
    ok: true,
    value: {
      provider,
      preset: form.preset,
      displayName: orNull(form.displayName),
      baseUrl: orNull(form.baseUrl),
      defaultModel: orNull(form.defaultModel),
      models: models.value,
      headers: headers.value,
      fallbackContextLength: fallback === '' ? null : Number(fallback),
      apiKey: orNull(form.apiKey),
    },
  };
}

function lines(text: string): string[] {
  return text
    .split('\n')
    .map((line) => line.trim())
    .filter((line) => line !== '');
}

function orNull(value: string): string | null {
  const trimmed = value.trim();
  return trimmed === '' ? null : trimmed;
}
