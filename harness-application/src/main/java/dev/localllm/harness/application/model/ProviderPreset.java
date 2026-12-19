package dev.localllm.harness.application.model;

import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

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
 * @param options settings only providers of this kind have, such as the path to a program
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
    List<ProviderModel> models,
    List<ProviderOption> options) {

  /**
   * Makes the lists immutable.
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
   * @param options settings of the kind
   */
  public ProviderPreset {
    models = List.copyOf(models);
    options = List.copyOf(options);
  }

  /**
   * Looks up an option of the preset.
   *
   * @param name option name
   * @return the option; empty if the preset has none of this name
   */
  public Optional<ProviderOption> option(String name) {
    return options.stream().filter(option -> option.name().equals(name)).findFirst();
  }

  /**
   * Completes the option values of a provider with the default values of the preset.
   *
   * @param own values set for the provider
   * @return the values in effect, in the order of the options; options without a value are left
   *     out
   */
  public Map<String, String> optionsWith(Map<String, String> own) {
    Map<String, String> values = new LinkedHashMap<>();
    for (ProviderOption option : options) {
      String value = own.getOrDefault(option.name(), option.defaultValue());
      if (value != null) {
        values.put(option.name(), value);
      }
    }
    return Collections.unmodifiableMap(values);
  }

  /**
   * Whether a provider of this preset needs an API key: the preset requires one, or a chosen
   * option value does.
   *
   * @param values option values in effect
   * @return {@code true} if a key is required
   */
  public boolean keyRequired(Map<String, String> values) {
    return keyRequired || values.entrySet().stream().anyMatch(entry -> option(entry.getKey())
        .flatMap(option -> option.choice(entry.getValue()))
        .map(ProviderOptionChoice::requiresKey)
        .orElse(false));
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
        settings.headers(), settings.fallbackContextLength(), ownOptionsOf(settings.options()));
  }

  private Map<String, String> ownOptionsOf(Map<String, String> values) {
    Map<String, String> own = new LinkedHashMap<>();
    values.forEach((name, value) -> {
      boolean preset = option(name)
          .map(option -> value.equals(option.defaultValue()))
          .orElse(false);
      if (!preset) {
        own.put(name, value);
      }
    });
    return own;
  }
}
