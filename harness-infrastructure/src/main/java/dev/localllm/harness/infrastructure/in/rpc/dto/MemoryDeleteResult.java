package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * Result of {@code memory.delete}.
 *
 * @param id full id of the removed entry
 */
public record MemoryDeleteResult(String id) {
}
