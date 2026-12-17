package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Result of {@code model.stop}.
 *
 * @param name unloaded model
 * @param pid its process, {@code null} when unknown
 */
public record StoppedModelDto(String name, @Nullable Long pid) {
}
