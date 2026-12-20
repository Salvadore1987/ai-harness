package dev.localllm.harness.application.fixture;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import dev.localllm.harness.application.model.MemoryEntry;
import dev.localllm.harness.application.model.MemoryId;
import dev.localllm.harness.application.port.out.MemoryPort;
import dev.localllm.harness.application.port.out.ProjectDirectoryPort;
import dev.localllm.harness.application.service.MemoryCatalog;
import dev.localllm.harness.application.service.MemoryVectors;

/**
 * Memory entries kept in insertion order.
 */
public final class InMemoryMemoryPort implements MemoryPort {

  private final Map<MemoryId, MemoryEntry> entries = new LinkedHashMap<>();

  /**
   * A catalog over this port that treats every directory but the chats one as a project.
   *
   * @return the catalog
   */
  public MemoryCatalog catalog() {
    return catalog(new FakeProjectDirectoryPort());
  }

  /**
   * A catalog over this port.
   *
   * @param projects tells a project from a chat
   * @return the catalog
   */
  public MemoryCatalog catalog(ProjectDirectoryPort projects) {
    return new MemoryCatalog(this, projects,
        new MemoryVectors(this, new InMemoryVectorIndexPort(), new FakeEmbeddingPort()));
  }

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
