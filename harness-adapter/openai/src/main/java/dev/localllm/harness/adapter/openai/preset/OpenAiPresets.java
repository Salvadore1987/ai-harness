package dev.localllm.harness.adapter.openai.preset;

import java.net.URI;
import java.util.List;
import java.util.Optional;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ProviderModel;
import dev.localllm.harness.application.model.ProviderPreset;

/**
 * The OpenAI-compatible presets. Addresses, models, context windows and the deviations of each
 * API were checked against the documentation of the providers on 2026-12-19; a model that the
 * API of a provider lists with its window, such as OpenRouter, Grok or Kimi, does not need one
 * here. Models that call tools only through another API (the OpenAI Responses API) are left
 * out.
 */
public final class OpenAiPresets {

  /** Id of the preset for any OpenAI-compatible API, whose address the user enters. */
  public static final String CUSTOM = "openai-compatible";

  private static final List<String> LOW_TO_HIGH = List.of("low", "medium", "high");

  private static final List<OpenAiPreset> ALL = List.of(
      preset("openai", "OpenAI", "https://api.openai.com/v1", "gpt-6.3-astra",
          "https://platform.openai.com/api-keys", true, false, true, List.of(),
          List.of(reasoning("gpt-6.3-astra", 922_000), reasoning("gpt-6.2-sol", 922_000))),
      preset("gemini", "Google Gemini", "https://generativelanguage.googleapis.com/v1beta/openai",
          "gemini-4-carbon", "https://aistudio.google.com/apikey", false, false, true,
          LOW_TO_HIGH,
          List.of(reasoning("gemini-4-carbon", 1_048_576), reasoning("gemini-4-neon", 1_048_576),
              reasoning("gemini-helium", 1_048_576), reasoning("gemini-3.8-flash", 1_048_576))),
      preset("grok", "xAI Grok", "https://api.grok.com/v1", "grok-4.7",
          "https://console.x.ai/team/default/api-keys", true, false, true, LOW_TO_HIGH,
          List.of(reasoning("grok-4.7", 500_000), reasoning("grok-4.6", 500_000),
              plain("grok-4.20-0309-non-reasoning", 1_000_000))),
      preset("kimi", "Moonshot Kimi", "https://api.moonshot.ai/v1", "kimi-k3.1-pro",
          "https://platform.kimi.ai/console/api-keys", true, true, true,
          List.of("low", "high", "max"),
          List.of(reasoning("kimi-k3.1-pro", 1_048_576),
              reasoning("kimi-k3.1-pro-highspeed", null), reasoning("kimi-k3", 1_048_576))),
      preset("deepseek", "DeepSeek", "https://api.deepseek.com", "deepseek-v4-pro",
          "https://platform.deepseek.com/api_keys", false, true, true,
          List.of("none", "low", "high", "max"),
          List.of(reasoning("deepseek-v4-pro", 1_048_576),
              reasoning("deepseek-flash", 1_048_576))),
      preset("mistral", "Mistral AI", "https://api.mistral.ai/v1", "mistral-large-4-0",
          "https://console.mistral.ai/api-keys", false, false, false, LOW_TO_HIGH,
          List.of(reasoning("mistral-large-4-0", null), plain("mistral-5-flash", 1_000_000),
              reasoning("mistral-small-latest", 256_000))),
      preset("openrouter", "OpenRouter", "https://openrouter.ai/api/v1",
          "anthropic/claude-sonnet-5.5", "https://openrouter.ai/keys", false, false, true,
          List.of(),
          List.of(reasoning("anthropic/claude-sonnet-5.5", null),
              reasoning("anthropic/claude-opus-5.5", null), reasoning("openai/gpt-5.5", null),
              reasoning("google/gemini-3.8-flash", null),
              reasoning("deepseek/deepseek-v4.1-flash", null))),
      preset("groq", "Groq", "https://api.groq.com/openai/v1", "openai/gpt-oss-120b",
          "https://console.groq.com/keys", true, false, true, LOW_TO_HIGH,
          List.of(reasoning("openai/gpt-oss-120b", 131_072),
              reasoning("openai/gpt-oss-20b", 131_072),
              plain("llama-3.3-70b-versatile", 131_072))),
      new OpenAiPreset(new ProviderPreset(CUSTOM, "Свой OpenAI-совместимый",
          ProviderKind.OPENAI_COMPATIBLE, null, null, false, null, false, List.of(), List.of()),
          false, true, List.of()));

  private OpenAiPresets() {
  }

  /**
   * Every preset, in the order they are offered.
   *
   * @return presets
   */
  public static List<OpenAiPreset> all() {
    return ALL;
  }

  /**
   * Finds a preset.
   *
   * @param id preset id, {@code null} for a provider without one
   * @return the preset, empty if this version does not know it
   */
  public static Optional<OpenAiPreset> find(@Nullable String id) {
    return ALL.stream().filter(preset -> preset.id().equals(id)).findFirst();
  }

  @SuppressWarnings("checkstyle:ParameterNumber")
  private static OpenAiPreset preset(String id, String displayName, String baseUrl,
      String defaultModel, String keysPage, boolean maxCompletionTokens,
      boolean replaysReasoning, boolean streamUsage, List<String> reasoningEfforts,
      List<ProviderModel> models) {
    return new OpenAiPreset(new ProviderPreset(id, displayName, ProviderKind.OPENAI_COMPATIBLE,
        URI.create(baseUrl), defaultModel, true, URI.create(keysPage), maxCompletionTokens,
        models, List.of()), replaysReasoning, streamUsage, reasoningEfforts);
  }

  private static ProviderModel reasoning(String name, @Nullable Integer contextLength) {
    return new ProviderModel(name, contextLength, true);
  }

  private static ProviderModel plain(String name, int contextLength) {
    return new ProviderModel(name, contextLength, false);
  }
}
