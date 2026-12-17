package dev.localllm.harness.application.dto.result;

import org.jspecify.annotations.Nullable;

/**
 * A model that has been unloaded from memory.
 *
 * @param name model tag
 * @param pid identifier of the process that served the model; {@code null} if unknown
 */
public record StoppedModelResult(String name, @Nullable Long pid) {
}
