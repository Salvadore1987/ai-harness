package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code provider.switch}.
 *
 * @param provider {@code ollama} or {@code anthropic}
 */
public record ProviderSwitchParams(@Nullable String provider) {
}
