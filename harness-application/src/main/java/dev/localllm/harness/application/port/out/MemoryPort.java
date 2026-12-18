package dev.localllm.harness.application.port.out;

import java.util.List;

import dev.localllm.harness.application.model.MemoryEntry;
import dev.localllm.harness.application.model.MemoryId;

/**
 * Storage of the long-term memory.
 */
public interface MemoryPort {

  /**
   * Reads every entry.
   *
   * @return current entries in the order they were created
   */
  List<MemoryEntry> findAll();

  /**
   * Stores a new entry or replaces an entry with the same id.
   *
   * @param entry entry to store
   */
  void save(MemoryEntry entry);

  /**
   * Removes an entry; an unknown id is ignored.
   *
   * @param id entry to remove
   */
  void delete(MemoryId id);
}
