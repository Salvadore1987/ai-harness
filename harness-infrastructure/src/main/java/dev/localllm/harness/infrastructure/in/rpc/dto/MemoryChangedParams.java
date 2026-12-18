package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * Params of the {@code memory.changed} notification: the model saved or removed an entry.
 *
 * @param entry the entry as saved, or as it was before removal
 * @param action {@code saved} or {@code forgotten}
 */
public record MemoryChangedParams(MemoryEntryDto entry, String action) {
}
