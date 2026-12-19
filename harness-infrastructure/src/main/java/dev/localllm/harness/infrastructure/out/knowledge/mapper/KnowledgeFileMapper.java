package dev.localllm.harness.infrastructure.out.knowledge.mapper;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import dev.localllm.harness.application.model.KnowledgeChunk;
import dev.localllm.harness.application.model.KnowledgeCollection;
import dev.localllm.harness.application.model.KnowledgeCollectionId;
import dev.localllm.harness.infrastructure.out.knowledge.dto.JsonlChunkLine;
import dev.localllm.harness.infrastructure.out.knowledge.dto.JsonlFileLine;
import dev.localllm.harness.infrastructure.out.knowledge.dto.KnowledgeManifest;

/**
 * Converts collections and chunks to the knowledge files and back.
 */
@Mapper
public interface KnowledgeFileMapper {

  /** Version of {@code manifest.json} written now. */
  int MANIFEST_VERSION = 1;

  /**
   * Builds the manifest of a collection.
   *
   * @param collection the collection
   * @return its manifest
   */
  @Mapping(target = "version", constant = "" + MANIFEST_VERSION)
  @Mapping(target = "cwd", source = "project")
  KnowledgeManifest toManifest(KnowledgeCollection collection);

  /**
   * Restores a collection from its manifest.
   *
   * @param manifest the manifest
   * @return the collection
   */
  @Mapping(target = "project", source = "cwd")
  KnowledgeCollection toCollection(KnowledgeManifest manifest);

  /**
   * Builds the line of a chunk.
   *
   * @param chunk the chunk
   * @param id its UUIDv7
   * @param ordinal row of its vector
   * @return its line
   */
  @Mapping(target = "id", source = "id")
  @Mapping(target = "ordinal", source = "ordinal")
  JsonlChunkLine toLine(KnowledgeChunk chunk, String id, int ordinal);

  /**
   * Restores a chunk from its line.
   *
   * @param line the line
   * @return the chunk
   */
  KnowledgeChunk toChunk(JsonlChunkLine line);

  /**
   * Builds the line of an indexed document.
   *
   * @param path document path
   * @param sha256 hash of its content
   * @param ordinals rows of its chunks
   * @return its line
   */
  @Mapping(target = "deleted", ignore = true)
  JsonlFileLine toFileLine(String path, String sha256, List<Integer> ordinals);

  /**
   * Builds the tombstone of a removed document.
   *
   * @param path document path
   * @return tombstone line
   */
  @Mapping(target = "sha256", ignore = true)
  @Mapping(target = "ordinals", ignore = true)
  @Mapping(target = "deleted", constant = "true")
  JsonlFileLine toTombstone(String path);

  /**
   * Writes an id as text.
   *
   * @param id identifier
   * @return its UUID text
   */
  default String toText(KnowledgeCollectionId id) {
    return id.toString();
  }

  /**
   * Reads an id.
   *
   * @param value UUID text
   * @return identifier
   */
  default KnowledgeCollectionId toCollectionId(String value) {
    return new KnowledgeCollectionId(UUID.fromString(value));
  }

  /**
   * Writes a directory as text.
   *
   * @param path directory; {@code null} for a global collection
   * @return its path text, or {@code null}
   */
  default @Nullable String toText(@Nullable Path path) {
    return path == null ? null : path.toString();
  }

  /**
   * Reads a directory.
   *
   * @param value path text; {@code null} for a global collection
   * @return directory, or {@code null}
   */
  default @Nullable Path toPath(@Nullable String value) {
    return value == null ? null : Path.of(value);
  }
}
