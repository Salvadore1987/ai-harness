package dev.localllm.harness.application.model;

import java.net.URI;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;

/**
 * Configuration of one provider in effect: everything needed to talk to it except its API key,
 * which is kept apart as a {@link Secret}. For a stored provider it is its {@link ProviderSettings}
 * completed with the values of its preset.
 *
 * @param provider id of the provider, such as {@code openai} or {@code grok-work}
 * @param displayName name of the provider for people
 * @param kind protocol the provider speaks
 * @param preset id of the {@link ProviderPreset} it was created from; {@code null} for a provider
 *     built from the environment
 * @param baseUrl address of the API
 * @param defaultModel model a new session of this provider starts with
 * @param models models of the preset and of the provider with their context windows, completing
 *     what the API reports
 * @param headers additional HTTP headers sent with every request
 * @param fallbackContextLength context window of a model nothing else tells about;
 *     {@code null} to use the default of the protocol
 * @param options values of the options of the kind in effect, by option name, such as the path
 *     to {@code claude}
 * @param source where the configuration comes from
 * @param settings what the user set; {@code null} for a provider built from the environment
 */
public record ProviderDefinition(
    ProviderId provider,
    String displayName,
    ProviderKind kind,
    @Nullable String preset,
    URI baseUrl,
    String defaultModel,
    List<ProviderModel> models,
    Map<String, String> headers,
    @Nullable Integer fallbackContextLength,
    Map<String, String> options,
    ProviderSource source,
    @Nullable ProviderSettings settings) {

  /**
   * Trims the names and makes the collections immutable; the headers and options keep their
   * order.
   *
   * @param provider id
   * @param displayName name for people
   * @param kind protocol
   * @param preset preset id
   * @param baseUrl API address
   * @param defaultModel model of a new session
   * @param models known models
   * @param headers additional headers
   * @param fallbackContextLength context window of an unknown model
   * @param options option values of the kind
   * @param source origin of the configuration
   * @param settings values set by the user
   */
  public ProviderDefinition {
    displayName = displayName.strip();
    defaultModel = defaultModel.strip();
    models = List.copyOf(models);
    headers = Collections.unmodifiableMap(new LinkedHashMap<>(headers));
    options = Collections.unmodifiableMap(new LinkedHashMap<>(options));
  }
}
