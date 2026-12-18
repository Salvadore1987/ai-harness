package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;

/**
 * Result of {@code memory.list}.
 *
 * @param entries entries, global first, then by project
 */
public record MemoryListResult(List<MemoryEntryDto> entries) {
}
