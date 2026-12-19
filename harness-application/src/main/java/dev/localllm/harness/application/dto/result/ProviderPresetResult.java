package dev.localllm.harness.application.dto.result;

import java.net.URI;
import java.util.List;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.ProviderKind;

/**
 * A preset as offered to the user.
 *
 * @param id id of the preset
 * @param displayName name of the provider
 * @param kind protocol
 * @param baseUrl address of the API; {@code null} if the user has to enter it
 * @param defaultModel model of a new session; {@code null} if the user has to enter it
 * @param keyRequired whether an API key is required
 * @param keysPage page where the user creates a key; {@code null} if there is none
 * @param models models with known context windows
 * @param options settings only providers of this kind have
 */
public record ProviderPresetResult(
    String id,
    String displayName,
    ProviderKind kind,
    @Nullable URI baseUrl,
    @Nullable String defaultModel,
    boolean keyRequired,
    @Nullable URI keysPage,
    List<ProviderModelResult> models,
    List<ProviderOptionResult> options) {
}
