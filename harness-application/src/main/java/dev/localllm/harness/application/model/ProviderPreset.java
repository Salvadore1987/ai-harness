package dev.localllm.harness.application.model;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.jspecify.annotations.Nullable;

/**
 * A template for adding a provider, such as OpenAI or xAI Grok: the user picks it and enters
 * only the API key, the rest can be changed.
 *
 * @param id id of the preset, such as {@code openai}; also the id suggested for the provider
 * @param displayName name of the provider for people
 * @param kind protocol of the provider
 * @param baseUrl address of the API; {@code null} if the user has to enter it
 * @param defaultModel model a new session starts with; {@code null} if the user has to enter it
 * @param keyRequired whether the API refuses requests without a key
 * @param keysPage page where the user creates an API key; {@code null} if there is none
 * @param maxCompletionTokens whether the API takes {@code max_completion_tokens} instead of
 *     {@code max_tokens}
 * @param models models of the provider with known context windows
 */
public record ProviderPreset(
    String id,
    String displayName,
    ProviderKind kind,
    @Nullable URI baseUrl,
    @Nullable String defaultModel,
    boolean keyRequired,
    @Nullable URI keysPage,
    boolean maxCompletionTokens,
    List<ProviderModel> models) {

  /**
   * Makes the model list immutable.
   *
   * @param id preset id
   * @param displayName name for people
   * @param kind protocol
   * @param baseUrl API address
   * @param defaultModel model of a new session
   * @param keyRequired whether a key is required
   * @param keysPage page of the API keys
   * @param maxCompletionTokens name of the token limit parameter
   * @param models known models
   */
  public ProviderPreset {
    models = List.copyOf(models);
  }

  /**
   * Lists the models of the preset completed with those of a provider: a provider model replaces
   * the preset model of the same name, the others follow in their order.
   *
   * @param own models set for the provider
   * @return preset models first, then the provider's own
   */
  public List<ProviderModel> modelsWith(List<ProviderModel> own) {
    Map<String, ProviderModel> byName = new LinkedHashMap<>();
    models.forEach(model -> byName.put(model.name(), model));
    own.forEach(model -> byName.put(model.name(), model));
    return List.copyOf(new ArrayList<>(byName.values()));
  }

  /**
   * Keeps only the values of a provider that differ from this preset, so that the others follow
   * the preset from now on.
   *
   * @param settings values set for a provider of this preset
   * @return the same settings without the values equal to those of the preset
   */
  public ProviderSettings ownValuesOf(ProviderSettings settings) {
    return new ProviderSettings(settings.provider(), settings.preset(),
        Objects.equals(settings.displayName(), displayName) ? null : settings.displayName(),
        Objects.equals(settings.baseUrl(), baseUrl) ? null : settings.baseUrl(),
        Objects.equals(settings.defaultModel(), defaultModel) ? null : settings.defaultModel(),
        settings.models().stream().filter(model -> !models.contains(model)).toList(),
        settings.headers(), settings.fallbackContextLength());
  }
}
