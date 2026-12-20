package dev.localllm.harness.application.fixture;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.IntStream;

import dev.localllm.harness.application.model.IndexedChunk;
import dev.localllm.harness.application.model.KnowledgeChunk;
import dev.localllm.harness.application.model.KnowledgeCollectionId;
import dev.localllm.harness.application.model.SearchHit;
import dev.localllm.harness.application.port.out.VectorIndexPort;

/**
 * Keeps the documents and chunks of each collection; search finds what {@link #found} set.
 */
public final class InMemoryVectorIndexPort implements VectorIndexPort {

  private final Map<KnowledgeCollectionId, Map<String, String>> documents =
      new ConcurrentHashMap<>();
  private final Map<KnowledgeCollectionId, Map<String, List<IndexedChunk>>> chunks =
      new ConcurrentHashMap<>();

  private final Map<KnowledgeCollectionId, List<SearchHit>> hits = new ConcurrentHashMap<>();

  @Override
  public Map<String, String> documents(KnowledgeCollectionId collection) {
    return Map.copyOf(documents.getOrDefault(collection, Map.of()));
  }

  /** The length of the texts stands in for the size on disk. */
  @Override
  public long sizeBytes(KnowledgeCollectionId collection) {
    return chunks(collection, 0).stream().mapToLong(item -> item.chunk().text().length()).sum();
  }

  @Override
  public void put(KnowledgeCollectionId collection, String path, String sha256,
      List<KnowledgeChunk> documentChunks, List<float[]> vectors) {
    documents.computeIfAbsent(collection, id -> new LinkedHashMap<>()).put(path, sha256);
    chunks.computeIfAbsent(collection, id -> new LinkedHashMap<>())
        .put(path, IntStream.range(0, documentChunks.size())
            .mapToObj(i -> new IndexedChunk(
                path + "#" + i, sha256, documentChunks.get(i), vectors.get(i)))
            .toList());
  }

  @Override
  public void remove(KnowledgeCollectionId collection, String path) {
    documents.getOrDefault(collection, new LinkedHashMap<>()).remove(path);
    chunks.getOrDefault(collection, new LinkedHashMap<>()).remove(path);
  }

  /** The hits set by {@link #found}, or without them the chunks by the similarity of vectors. */
  @Override
  public List<SearchHit> search(KnowledgeCollectionId collection, float[] query, int limit) {
    List<SearchHit> found = hits.get(collection);
    if (found != null) {
      return found.stream().limit(limit).toList();
    }
    return chunks(collection, query.length).stream()
        .map(item -> new SearchHit(collection, item.chunk(), IntStream.range(0, query.length)
            .mapToDouble(i -> Objects.requireNonNull(item.vector())[i] * query[i]).sum()))
        .sorted(Comparator.comparingDouble(SearchHit::score).reversed())
        .limit(limit)
        .toList();
  }

  @Override
  public List<IndexedChunk> chunks(KnowledgeCollectionId collection, int dimensions) {
    return chunks.getOrDefault(collection, Map.of()).values().stream()
        .flatMap(List::stream)
        .toList();
  }

  @Override
  public void drop(KnowledgeCollectionId collection) {
    documents.remove(collection);
    chunks.remove(collection);
  }

  /**
   * Adds a hit that every search of the collection returns, in the order they are added.
   *
   * @param collection the collection
   * @param text fragment, also the name of its source
   * @param score similarity
   */
  public void found(KnowledgeCollectionId collection, String text, double score) {
    hits.computeIfAbsent(collection, id -> new ArrayList<>()).add(new SearchHit(
        collection, new KnowledgeChunk("/docs/" + text + ".md", text, 1, 3, null), score));
  }

  /**
   * Chunks of an indexed document.
   *
   * @param collection the collection
   * @param path document key
   * @return its chunks; empty if it is not indexed
   */
  public List<KnowledgeChunk> chunks(KnowledgeCollectionId collection, String path) {
    return chunks.getOrDefault(collection, Map.of()).getOrDefault(path, List.of()).stream()
        .map(IndexedChunk::chunk)
        .toList();
  }
}
