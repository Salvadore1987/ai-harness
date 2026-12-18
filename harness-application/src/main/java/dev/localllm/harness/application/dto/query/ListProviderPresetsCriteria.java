package dev.localllm.harness.application.dto.query;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.ProviderKind;

/**
 * Filter for the list of provider presets.
 *
 * @param kind only presets of this protocol; {@code null} for all
 */
public record ListProviderPresetsCriteria(@Nullable ProviderKind kind) {
}
