package dev.localllm.harness.infrastructure.out.knowledge.mapper;

import java.util.List;

import org.jspecify.annotations.Nullable;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import dev.localllm.harness.application.model.EmbeddingProfile;
import dev.localllm.harness.application.model.IndexedChunk;
import dev.localllm.harness.application.model.KnowledgeBundle;
import dev.localllm.harness.application.model.KnowledgeChunk;
import dev.localllm.harness.application.model.KnowledgeSource;
import dev.localllm.harness.infrastructure.out.knowledge.dto.KnowledgeBundleLine;
import dev.localllm.harness.infrastructure.out.knowledge.dto.KnowledgeBundleManifest;

/**
 * Converts bundles to the exported files and back.
 */
@Mapper
public interface KnowledgeBundleMapper {

  /** Version of the bundle format written and read now. */
  int BUNDLE_VERSION = 1;

  /**
   * Builds the manifest of a bundle.
   *
   * @param bundle the bundle
   * @return its manifest
   */
  @Mapping(target = "version", constant = "" + BUNDLE_VERSION)
  @Mapping(target = "chunks", expression = "java(bundle.chunks().size())")
  KnowledgeBundleManifest toManifest(KnowledgeBundle bundle);

  /**
   * Describes the embedding model.
   *
   * @param profile the model
   * @return its description
   */
  @Mapping(target = "normalized", constant = "true")
  @Mapping(target = "distance", constant = "cosine")
  KnowledgeBundleManifest.Embedding toEmbedding(EmbeddingProfile profile);

  /**
   * Describes a source.
   *
   * @param source the source
   * @return its kind and name
   */
  @Mapping(target = "name", source = "location")
  KnowledgeBundleManifest.Source toSource(KnowledgeSource source);

  /**
   * Restores a source.
   *
   * @param source kind and name
   * @return the source
   */
  @Mapping(target = "location", source = "name")
  KnowledgeSource toSource(KnowledgeBundleManifest.Source source);

  /**
   * Restores a bundle.
   *
   * @param manifest its manifest
   * @param chunks its chunks
   * @return the bundle
   */
  @Mapping(target = "chunks", source = "chunks")
  KnowledgeBundle toBundle(KnowledgeBundleManifest manifest, List<IndexedChunk> chunks);

  /**
   * Builds the line of a chunk.
   *
   * @param chunk the chunk
   * @param source name of its source
   * @param sessionId its session; {@code null} for a file
   * @param embedding its vector; {@code null} to leave it out
   * @return its line
   */
  @Mapping(target = "text", source = "chunk.chunk.text")
  @Mapping(target = "metadata", expression = "java(toMetadata(chunk, source, sessionId))")
  @Mapping(target = "embedding", source = "embedding")
  KnowledgeBundleLine toLine(IndexedChunk chunk, String source, @Nullable String sessionId,
      float @Nullable [] embedding);

  /**
   * Restores a chunk.
   *
   * @param line its line
   * @param vector its vector; {@code null} in a bundle without vectors
   * @return the chunk
   */
  @Mapping(target = "sha256", source = "line.metadata.sha256")
  @Mapping(target = "chunk", source = "line")
  @Mapping(target = "vector", source = "vector")
  IndexedChunk toChunk(KnowledgeBundleLine line, float @Nullable [] vector);

  /**
   * Describes where a chunk comes from.
   *
   * @param chunk the chunk
   * @param source name of its source
   * @param sessionId its session; {@code null} for a file
   * @return the metadata
   */
  @Mapping(target = "source", source = "source")
  @Mapping(target = "path", source = "chunk.chunk.source")
  @Mapping(target = "startLine", source = "chunk.chunk.startLine")
  @Mapping(target = "endLine", source = "chunk.chunk.endLine")
  @Mapping(target = "title", source = "chunk.chunk.title")
  KnowledgeBundleLine.Metadata toMetadata(IndexedChunk chunk, String source,
      @Nullable String sessionId);

  /**
   * Restores the text and the place of a chunk.
   *
   * @param line its line
   * @return the chunk
   */
  @Mapping(target = "source", source = "metadata.path")
  @Mapping(target = "startLine", source = "metadata.startLine")
  @Mapping(target = "endLine", source = "metadata.endLine")
  @Mapping(target = "title", source = "metadata.title")
  KnowledgeChunk toKnowledgeChunk(KnowledgeBundleLine line);
}
