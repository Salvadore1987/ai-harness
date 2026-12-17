package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * A model of the provider as the client lists it.
 *
 * @param name model tag
 * @param parameterSize parameter count such as {@code 27B}, empty when unknown
 * @param quantization quantization level, empty when unknown
 * @param thinkingSupported whether the model can think
 * @param toolsSupported whether the model can call tools
 * @param pid process of the loaded model, {@code null} when not loaded
 */
public record ModelSummaryDto(
    String name,
    String parameterSize,
    String quantization,
    boolean thinkingSupported,
    boolean toolsSupported,
    @Nullable Long pid) {
}
