package dev.localllm.harness.application.service;

import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.exception.HarnessException;
import dev.localllm.harness.application.model.KnowledgeChunk;
import dev.localllm.harness.application.model.KnowledgeCollectionId;
import dev.localllm.harness.application.model.MemoryEntry;
import dev.localllm.harness.application.model.MemoryId;
import dev.localllm.harness.application.port.out.EmbeddingPort;
import dev.localllm.harness.application.port.out.MemoryPort;
import dev.localllm.harness.application.port.out.VectorIndexPort;

/**
 * Vectors of the memory entries, kept in the vector index next to the knowledge collections.
 *
 * <p>They only improve the choice of entries, so no failure leaves this class: without Ollama or
 * its embedding model the memory works as if there were no vectors. Entries missed by a failure,
 * or embedded by another model, are embedded on the next call. The index holds no text: a
 * forgotten fact does not stay in it.
 */
public class MemoryVectors {

  /** Index of the memory; it has no manifest, so it is not a collection of the user. */
  static final KnowledgeCollectionId INDEX = new KnowledgeCollectionId(new UUID(0, 0));

  private final MemoryPort memoryPort;
  private final VectorIndexPort vectorIndexPort;
  private final EmbeddingPort embeddingPort;
  private @Nullable Query lastQuery;

  /**
   * Creates the vectors.
   *
   * @param memoryPort storage of the entries
   * @param vectorIndexPort stores and searches the vectors
   * @param embeddingPort embeds the entries and the questions
   */
  public MemoryVectors(MemoryPort memoryPort, VectorIndexPort vectorIndexPort,
      EmbeddingPort embeddingPort) {
    this.memoryPort = memoryPort;
    this.vectorIndexPort = vectorIndexPort;
    this.embeddingPort = embeddingPort;
  }

  /** Embeds the entries that are new or changed; does nothing if they cannot be embedded. */
  public synchronized void refresh() {
    attempt(() -> {
      synchronize();
      return List.of();
    });
  }

  /**
   * Orders the entries by their similarity to a question.
   *
   * @param question text of the user
   * @return ids of the entries, closest first; empty if the question cannot be embedded
   */
  public synchronized List<MemoryId> closest(String question) {
    return attempt(() -> {
      synchronize();
      Query query = lastQuery;
      // Every step of an agent turn asks with the same question.
      if (query == null || !query.text().equals(question)) {
        query = new Query(question, embeddingPort.embedQuery(question));
        lastQuery = query;
      }
      return vectorIndexPort.search(INDEX, query.vector(), Integer.MAX_VALUE).stream()
          .map(hit -> new MemoryId(UUID.fromString(hit.chunk().source())))
          .toList();
    });
  }

  private static List<MemoryId> attempt(Supplier<List<MemoryId>> action) {
    try {
      return action.get();
    } catch (HarnessException | UncheckedIOException | CancellationException e) {
      return List.of();
    }
  }

  private void synchronize() {
    List<MemoryEntry> entries = memoryPort.findAll();
    String model = embeddingPort.profile() + " ";
    Map<String, String> indexed = new HashMap<>(vectorIndexPort.documents(INDEX));
    if (indexed.values().stream().anyMatch(version -> !version.startsWith(model))) {
      vectorIndexPort.drop(INDEX);
      indexed.clear();
    }
    List<MemoryEntry> changed = entries.stream()
        .filter(entry -> !(model + entry.updatedAt()).equals(indexed.get(entry.id().toString())))
        .toList();
    entries.forEach(entry -> indexed.remove(entry.id().toString()));
    indexed.keySet().forEach(removed -> vectorIndexPort.remove(INDEX, removed));
    if (changed.isEmpty()) {
      return;
    }
    List<float[]> vectors =
        embeddingPort.embedDocuments(changed.stream().map(MemoryEntry::text).toList());
    for (int i = 0; i < changed.size(); i++) {
      String id = changed.get(i).id().toString();
      vectorIndexPort.put(INDEX, id, model + changed.get(i).updatedAt(),
          List.of(new KnowledgeChunk(id, "", 1, 1, null)), List.of(vectors.get(i)));
    }
  }

  // Compared by its text only.
  @SuppressWarnings("ArrayRecordComponent")
  private record Query(String text, float[] vector) {
  }
}
