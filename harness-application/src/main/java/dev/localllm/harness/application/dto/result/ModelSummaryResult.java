package dev.localllm.harness.application.dto.result;

import org.jspecify.annotations.Nullable;

/**
 * An installed model as shown to the user.
 *
 * @param name model tag
 * @param parameterSize parameter count, for example {@code 27B}
 * @param quantization quantization level, for example {@code Q4_K_M}
 * @param thinkingSupported whether the model can reason before answering
 * @param toolsSupported whether the model can call tools, natively or through a text protocol
 * @param pid identifier of the local process serving the model, filled in by the model list;
 *     {@code null} if the model is not loaded or its process is unknown
 */
public record ModelSummaryResult(
    String name,
    String parameterSize,
    String quantization,
    boolean thinkingSupported,
    boolean toolsSupported,
    @Nullable Long pid) {
}
