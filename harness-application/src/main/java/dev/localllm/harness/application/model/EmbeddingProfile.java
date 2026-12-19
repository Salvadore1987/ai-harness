package dev.localllm.harness.application.model;

/**
 * Embedding model a collection was indexed with. Vectors are comparable only between equal
 * profiles: the same model, dimensions, document prefix and query instruction.
 *
 * @param provider provider of the model, such as {@code ollama}
 * @param model model name
 * @param dimensions length of a vector
 * @param documentPrefix text put before every document; empty for none
 * @param queryInstruction text put before every query; empty for none
 */
public record EmbeddingProfile(String provider, String model, int dimensions,
    String documentPrefix, String queryInstruction) {

  /**
   * Prepares a document for embedding.
   *
   * @param text document text
   * @return text with the document prefix
   */
  public String document(String text) {
    return documentPrefix + text;
  }

  /**
   * Prepares a query for embedding.
   *
   * @param text query text
   * @return text with the query instruction
   */
  public String query(String text) {
    return queryInstruction + text;
  }
}
