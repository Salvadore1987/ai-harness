package dev.localllm.harness.application.fixture;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import dev.localllm.harness.application.model.MemoryEntry;
import dev.localllm.harness.application.model.MemoryId;
import dev.localllm.harness.application.port.out.MemoryPort;

/**
 * Memory entries kept in insertion order.
 */
public final class InMemoryMemoryPort implements MemoryPort {

  private final Map<MemoryId, MemoryEntry> entries = new LinkedHashMap<>();

  @Override
  public synchronized List<MemoryEntry> findAll() {
    return new ArrayList<>(entries.values());
  }

  @Override
  public synchronized void save(MemoryEntry entry) {
    entries.put(entry.id(), entry);
  }

  @Override
  public synchronized void delete(MemoryId id) {
    entries.remove(id);
  }
}
