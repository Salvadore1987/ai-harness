/** Longest model name shown in full; longer ones lose their middle. */
export const MODEL_NAME_LENGTH = 32;

/**
 * Model name for display: without the registry and namespace (`hf.co/user/`), and when still
 * longer than `max`, with the middle replaced by `…` so the start and the tag (`:IQ2_M`) stay.
 * The full name goes into tooltips and requests.
 */
export function shortModelName(name: string, max = MODEL_NAME_LENGTH): string {
  const base = name.slice(name.lastIndexOf('/') + 1) || name;
  if (base.length <= max) {
    return base;
  }
  const colon = base.lastIndexOf(':');
  const tag = colon > 0 && base.length - colon <= max / 2 ? base.slice(colon) : '';
  const tail = Math.max(tag.length, Math.floor((max - 1) / 3));
  const head = max - 1 - tail;
  return `${base.slice(0, head)}…${base.slice(base.length - tail)}`;
}

/**
 * The model a `/model` argument names: the exact name, otherwise the only model whose full or
 * short name starts with it (`Qwen3.8-27B` for `hf.co/user/Qwen3.8-27B-…:IQ2_M`); `null` when
 * none or several match.
 */
export function resolveModel(names: readonly string[], typed: string): string | null {
  if (names.includes(typed)) {
    return typed;
  }
  const lower = typed.toLowerCase();
  const matches = names.filter((name) => {
    const base = name.slice(name.lastIndexOf('/') + 1).toLowerCase();
    return name.toLowerCase().startsWith(lower) || base.startsWith(lower);
  });
  return matches.length === 1 ? (matches[0] ?? null) : null;
}
