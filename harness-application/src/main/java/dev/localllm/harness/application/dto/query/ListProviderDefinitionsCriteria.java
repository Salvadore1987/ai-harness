package dev.localllm.harness.application.dto.query;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.ProviderKind;

/**
 * Filter for the list of provider configurations.
 *
 * @param kind only providers of this protocol; {@code null} for all
 */
public record ListProviderDefinitionsCriteria(@Nullable ProviderKind kind) {
}
