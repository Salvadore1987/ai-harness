package dev.localllm.harness.application.model;

import org.jspecify.annotations.Nullable;

/**
 * A chunk as it is kept in an index or a bundle.
 *
 * @param id UUIDv7 of the chunk
 * @param sha256 hash its document was indexed at
 * @param chunk the chunk; its source is the key of the document
 * @param vector normalized vector; {@code null} in a bundle without vectors
 */
// Carried, never compared: the identity of a chunk is its id.
@SuppressWarnings("ArrayRecordComponent")
public record IndexedChunk(String id, String sha256, KnowledgeChunk chunk,
    float @Nullable [] vector) {
}
