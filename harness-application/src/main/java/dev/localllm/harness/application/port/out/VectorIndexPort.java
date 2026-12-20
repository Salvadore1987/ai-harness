package dev.localllm.harness.application.port.out;

import java.util.List;
import java.util.Map;

import dev.localllm.harness.application.model.IndexedChunk;
import dev.localllm.harness.application.model.KnowledgeChunk;
import dev.localllm.harness.application.model.KnowledgeCollectionId;
import dev.localllm.harness.application.model.SearchHit;

/**
 * Chunks and their vectors of each collection, searched by similarity.
 */
public interface VectorIndexPort {

  /**
   * Lists the indexed documents of a collection.
   *
   * @param collection the collection
   * @return document path to the SHA-256 it was indexed at
   */
  Map<String, String> documents(KnowledgeCollectionId collection);

  /**
   * Tells how much the index of a collection takes on disk.
   *
   * @param collection the collection
   * @return bytes; 0 for an unknown collection
   */
  long sizeBytes(KnowledgeCollectionId collection);

  /**
   * Replaces the chunks of a document.
   *
   * @param collection the collection
   * @param path document path
   * @param sha256 hash of the indexed content
   * @param chunks chunks of the document
   * @param vectors normalized vectors, one per chunk, in the same order
   */
  void put(KnowledgeCollectionId collection, String path, String sha256,
      List<KnowledgeChunk> chunks, List<float[]> vectors);

  /**
   * Removes the chunks of a document; an unknown path is ignored.
   *
   * @param collection the collection
   * @param path document path
   */
  void remove(KnowledgeCollectionId collection, String path);

  /**
   * Finds the chunks closest to a query.
   *
   * @param collection the collection
   * @param query normalized query vector
   * @param limit most hits to return
   * @return hits, closest first
   */
  List<SearchHit> search(KnowledgeCollectionId collection, float[] query, int limit);

  /**
   * Reads every chunk of the indexed documents with its vector.
   *
   * @param collection the collection
   * @param dimensions length of its vectors
   * @return chunks in the order they were indexed
   */
  List<IndexedChunk> chunks(KnowledgeCollectionId collection, int dimensions);

  /**
   * Deletes the whole index of a collection; an unknown collection is ignored.
   *
   * @param collection the collection
   */
  void drop(KnowledgeCollectionId collection);
}
