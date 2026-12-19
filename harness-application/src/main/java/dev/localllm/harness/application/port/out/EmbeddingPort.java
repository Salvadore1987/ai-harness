package dev.localllm.harness.application.port.out;

import java.util.List;

import dev.localllm.harness.application.model.EmbeddingProfile;

/**
 * Turns text into vectors with the active embedding model.
 */
public interface EmbeddingPort {

  /**
   * Embeds documents, adding the document prefix of the profile.
   *
   * @param texts documents, in order
   * @return normalized vectors, one per document, in the same order
   */
  List<float[]> embedDocuments(List<String> texts);

  /**
   * Embeds a search query, adding the query instruction of the profile.
   *
   * @param text the query
   * @return normalized vector
   */
  float[] embedQuery(String text);

  /**
   * Describes the active embedding model.
   *
   * @return its profile
   */
  EmbeddingProfile profile();
}
