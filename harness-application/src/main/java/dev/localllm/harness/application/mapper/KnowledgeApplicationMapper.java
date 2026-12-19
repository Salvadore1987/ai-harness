package dev.localllm.harness.application.mapper;

import java.nio.file.Path;

import org.jspecify.annotations.Nullable;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import dev.localllm.harness.application.dto.result.IndexingResult;
import dev.localllm.harness.application.dto.result.KnowledgeCollectionResult;
import dev.localllm.harness.application.dto.result.KnowledgeProgressResult;
import dev.localllm.harness.application.dto.result.KnowledgeSourceResult;
import dev.localllm.harness.application.model.KnowledgeCollection;
import dev.localllm.harness.application.model.KnowledgeCollectionId;
import dev.localllm.harness.application.model.KnowledgeSource;

/**
 * Converts knowledge collections and indexing figures into use case results.
 */
@Mapper
public interface KnowledgeApplicationMapper {

  /**
   * Describes a collection.
   *
   * @param collection the collection
   * @param documents indexed documents
   * @param indexing whether it is being indexed now
   * @return the result
   */
  @Mapping(target = "embeddingModel", source = "collection.embedding.model")
  @Mapping(target = "dimensions", source = "collection.embedding.dimensions")
  KnowledgeCollectionResult toCollectionResult(KnowledgeCollection collection, int documents,
      boolean indexing);

  /**
   * Describes a source.
   *
   * @param source the source
   * @return the result
   */
  KnowledgeSourceResult toSourceResult(KnowledgeSource source);

  /**
   * Describes the progress of an indexing.
   *
   * @param collection the collection being indexed
   * @param done documents embedded so far
   * @param total documents to embed
   * @return the result
   */
  @Mapping(target = "collectionId", source = "collection.id")
  @Mapping(target = "collection", source = "collection.name")
  KnowledgeProgressResult toProgressResult(KnowledgeCollection collection, int done, int total);

  /**
   * Describes the outcome of an indexing.
   *
   * @param collection collection name
   * @param indexed new and changed documents embedded
   * @param removed documents that vanished
   * @param unchanged documents left as they were
   * @param chunks chunks embedded
   * @param cancelled whether it stopped before the end
   * @return the result
   */
  IndexingResult toIndexingResult(String collection, int indexed, int removed, int unchanged,
      int chunks, boolean cancelled);

  /**
   * Writes a collection id as text.
   *
   * @param id the id
   * @return its UUID
   */
  default String toText(KnowledgeCollectionId id) {
    return id.toString();
  }

  /**
   * Writes a path as text.
   *
   * @param path the path, may be absent
   * @return the path; {@code null} for none
   */
  default @Nullable String toText(@Nullable Path path) {
    return path == null ? null : path.toString();
  }
}
