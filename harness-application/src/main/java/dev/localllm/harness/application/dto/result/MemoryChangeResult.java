package dev.localllm.harness.application.dto.result;

import dev.localllm.harness.application.model.MemoryChangeAction;

/**
 * A change of the memory made by the model during a turn.
 *
 * @param action saved or forgotten
 * @param entry the entry as it was saved or before it was removed
 */
public record MemoryChangeResult(MemoryChangeAction action, MemoryEntryResult entry) {
}
