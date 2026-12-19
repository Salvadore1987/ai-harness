package dev.localllm.harness.application.dto.result;

import java.util.List;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.ProviderOptionType;

/**
 * A setting only providers of one kind have, as a preset offers it.
 *
 * @param name option name
 * @param type values the option takes
 * @param choices values of a choice; empty for other types
 * @param defaultValue value used while the user sets none; {@code null} for none
 */
public record ProviderOptionResult(
    String name,
    ProviderOptionType type,
    List<ProviderOptionChoiceResult> choices,
    @Nullable String defaultValue) {
}
