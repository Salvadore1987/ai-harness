package dev.localllm.harness.application.mapper;

import java.nio.file.Path;

import org.jspecify.annotations.Nullable;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import dev.localllm.harness.application.dto.command.ToggleKnowledgeCommand;
import dev.localllm.harness.application.dto.result.ExportedCollectionResult;
import dev.localllm.harness.application.dto.result.ImportedCollectionResult;
import dev.localllm.harness.application.dto.result.IndexingResult;
import dev.localllm.harness.application.dto.result.KnowledgeCollectionResult;
import dev.localllm.harness.application.dto.result.KnowledgeHitResult;
import dev.localllm.harness.application.dto.result.KnowledgeProgressResult;
import dev.localllm.harness.application.dto.result.KnowledgeSourceResult;
import dev.localllm.harness.application.dto.result.KnowledgeToggleResult;
import dev.localllm.harness.application.model.KnowledgeCollection;
import dev.localllm.harness.application.model.KnowledgeCollectionId;
import dev.localllm.harness.application.model.KnowledgeSource;
import dev.localllm.harness.application.model.SearchHit;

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
   * @param sizeBytes bytes its index takes on disk
   * @param indexing whether it is being indexed now
   * @return the result
   */
  @Mapping(target = "embeddingModel", source = "collection.embedding.model")
  @Mapping(target = "dimensions", source = "collection.embedding.dimensions")
  KnowledgeCollectionResult toCollectionResult(KnowledgeCollection collection, int documents,
      long sizeBytes, boolean indexing);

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
   * Describes an exported collection.
   *
   * @param collection collection name
   * @param file written file
   * @param chunks exported chunks
   * @param vectors whether the vectors were exported
   * @return the result
   */
  ExportedCollectionResult toExportedCollectionResult(String collection, Path file, int chunks,
      boolean vectors);

  /**
   * Describes an imported collection.
   *
   * @param collection name it got
   * @param documents imported documents
   * @param chunks imported chunks
   * @param reembedded whether the vectors were made anew
   * @return the result
   */
  ImportedCollectionResult toImportedCollectionResult(String collection, int documents,
      int chunks, boolean reembedded);

  /**
   * Describes a found fragment.
   *
   * @param collection name of its collection
   * @param hit the fragment and its similarity
   * @return the result
   */
  @Mapping(target = "collection", source = "collection")
  @Mapping(target = "source", source = "hit.chunk.source")
  @Mapping(target = "startLine", source = "hit.chunk.startLine")
  @Mapping(target = "endLine", source = "hit.chunk.endLine")
  @Mapping(target = "title", source = "hit.chunk.title")
  @Mapping(target = "text", source = "hit.chunk.text")
  @Mapping(target = "score", source = "hit.score")
  KnowledgeHitResult toHitResult(String collection, SearchHit hit);

  /**
   * Describes the knowledge base switch after a change.
   *
   * @param command accepted change
   * @return toggle result
   */
  KnowledgeToggleResult toKnowledgeToggleResult(ToggleKnowledgeCommand command);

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
