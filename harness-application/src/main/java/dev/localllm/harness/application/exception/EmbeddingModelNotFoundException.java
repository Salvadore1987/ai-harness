package dev.localllm.harness.application.exception;

/**
 * Thrown when the embedding model is not installed in Ollama.
 */
public class EmbeddingModelNotFoundException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "300013";

  /**
   * Creates the exception.
   *
   * @param model name of the embedding model
   */
  public EmbeddingModelNotFoundException(String model) {
    super(CODE, "Embedding model " + model + " is not installed, run: ollama pull " + model);
  }
}
