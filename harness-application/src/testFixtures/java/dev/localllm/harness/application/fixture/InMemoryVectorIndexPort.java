package dev.localllm.harness.application.fixture;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import dev.localllm.harness.application.model.KnowledgeChunk;
import dev.localllm.harness.application.model.KnowledgeCollectionId;
import dev.localllm.harness.application.model.SearchHit;
import dev.localllm.harness.application.port.out.VectorIndexPort;

/**
 * Keeps the documents and chunks of each collection; search finds nothing.
 */
public final class InMemoryVectorIndexPort implements VectorIndexPort {

  private final Map<KnowledgeCollectionId, Map<String, String>> documents =
      new ConcurrentHashMap<>();
  private final Map<KnowledgeCollectionId, Map<String, List<KnowledgeChunk>>> chunks =
      new ConcurrentHashMap<>();

  @Override
  public Map<String, String> documents(KnowledgeCollectionId collection) {
    return Map.copyOf(documents.getOrDefault(collection, Map.of()));
  }

  @Override
  public void put(KnowledgeCollectionId collection, String path, String sha256,
      List<KnowledgeChunk> documentChunks, List<float[]> vectors) {
    documents.computeIfAbsent(collection, id -> new LinkedHashMap<>()).put(path, sha256);
    chunks.computeIfAbsent(collection, id -> new LinkedHashMap<>())
        .put(path, List.copyOf(documentChunks));
  }

  @Override
  public void remove(KnowledgeCollectionId collection, String path) {
    documents.getOrDefault(collection, new LinkedHashMap<>()).remove(path);
    chunks.getOrDefault(collection, new LinkedHashMap<>()).remove(path);
  }

  @Override
  public List<SearchHit> search(KnowledgeCollectionId collection, float[] query, int limit) {
    return List.of();
  }

  @Override
  public void drop(KnowledgeCollectionId collection) {
    documents.remove(collection);
    chunks.remove(collection);
  }

  /**
   * Chunks of an indexed document.
   *
   * @param collection the collection
   * @param path document key
   * @return its chunks; empty if it is not indexed
   */
  public List<KnowledgeChunk> chunks(KnowledgeCollectionId collection, String path) {
    return chunks.getOrDefault(collection, Map.of()).getOrDefault(path, List.of());
  }
}
