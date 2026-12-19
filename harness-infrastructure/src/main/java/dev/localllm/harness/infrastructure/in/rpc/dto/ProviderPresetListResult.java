package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;

/**
 * Result of {@code provider.presets.list}.
 *
 * @param presets presets in the order they are offered
 */
public record ProviderPresetListResult(List<ProviderPresetDto> presets) {
}
