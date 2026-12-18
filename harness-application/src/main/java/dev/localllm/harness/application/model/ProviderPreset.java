package dev.localllm.harness.application.model;

import java.net.URI;
import java.util.List;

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
}
