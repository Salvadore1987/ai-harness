package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;

/**
 * A provider configuration as the user entered it; empty values follow the preset. The only
 * place of the protocol that carries an API key.
 *
 * @param provider provider id
 * @param preset preset id
 * @param displayName name for people; {@code null} for the preset name
 * @param baseUrl address of the API; {@code null} for the preset address
 * @param defaultModel model of a new session; {@code null} for the preset model
 * @param models models with their windows; {@code null} for none
 * @param headers additional HTTP headers; {@code null} for none
 * @param fallbackContextLength window of an unknown model; {@code null} for the default
 * @param options values of the options of the kind; {@code null} keeps the stored ones
 * @param apiKey API key; {@code null} or empty to keep the stored one
 */
public record ProviderDraftDto(
    @Nullable String provider,
    @Nullable String preset,
    @Nullable String displayName,
    @Nullable String baseUrl,
    @Nullable String defaultModel,
    @Nullable List<ProviderModelDto> models,
    @Nullable Map<String, String> headers,
    @Nullable Integer fallbackContextLength,
    @Nullable Map<String, String> options,
    @Nullable String apiKey) {

  /**
   * Describes the draft without the key, so that a log line never carries it.
   *
   * @return the draft with the key masked
   */
  @Override
  public String toString() {
    return "ProviderDraftDto[provider=" + provider + ", preset=" + preset + ", baseUrl="
        + baseUrl + ", defaultModel=" + defaultModel + ", apiKey="
        + (apiKey == null || apiKey.isEmpty() ? "none" : "***") + "]";
  }
}
