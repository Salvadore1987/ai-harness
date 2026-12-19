package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;

import org.jspecify.annotations.Nullable;

/**
 * A setting only providers of one kind have, such as the sign-in mode of Claude Code.
 *
 * @param name option name, the key in {@code options}
 * @param type text, choice or positive-integer
 * @param choices allowed values of a {@code CHOICE}; empty for other types
 * @param defaultValue value in effect when none is set; {@code null} if there is none
 */
public record ProviderOptionDto(
    String name,
    String type,
    List<ProviderOptionChoiceDto> choices,
    @Nullable String defaultValue) {
}
