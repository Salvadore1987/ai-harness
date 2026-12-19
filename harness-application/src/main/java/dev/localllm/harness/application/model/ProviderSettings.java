package dev.localllm.harness.application.model;

import java.net.URI;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.jspecify.annotations.Nullable;

/**
 * What the user set for a stored provider: the preset it was created from and only the values
 * that differ from it. Everything left empty comes from the preset when the provider is read, so
 * a newer catalog reaches the providers added earlier.
 *
 * @param provider id of the provider
 * @param preset id of the preset
 * @param displayName own name; {@code null} for the name of the preset
 * @param baseUrl own address; {@code null} for the address of the preset
 * @param defaultModel own default model; {@code null} for the model of the preset
 * @param models own models and own context windows of preset models
 * @param headers additional HTTP headers in their order
 * @param fallbackContextLength context window of an unknown model; {@code null} for the default
 * @param options own values of the options of the kind, by option name
 */
public record ProviderSettings(
    ProviderId provider,
    String preset,
    @Nullable String displayName,
    @Nullable URI baseUrl,
    @Nullable String defaultModel,
    List<ProviderModel> models,
    Map<String, String> headers,
    @Nullable Integer fallbackContextLength,
    Map<String, String> options) {

  /**
   * Checks the required values, trims the names and makes the collections immutable; the headers
   * keep their order.
   *
   * @param provider id
   * @param preset preset id
   * @param displayName own name
   * @param baseUrl own address
   * @param defaultModel own default model
   * @param models own models
   * @param headers additional headers
   * @param fallbackContextLength context window of an unknown model
   * @param options own option values; {@code null} for none
   * @throws NullPointerException if the id or the preset is missing
   */
  public ProviderSettings {
    Objects.requireNonNull(provider, "provider");
    Objects.requireNonNull(preset, "preset");
    displayName = displayName == null ? null : displayName.strip();
    defaultModel = defaultModel == null ? null : defaultModel.strip();
    models = List.copyOf(models);
    headers = Collections.unmodifiableMap(new LinkedHashMap<>(headers));
    options = options == null
        ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(options));
  }
}
