package dev.localllm.harness.application.exception;

/**
 * Thrown when a folder or file added to a collection does not exist.
 */
public class KnowledgeSourceNotFoundException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "300014";

  private final String path;

  /**
   * Creates the exception.
   *
   * @param path the missing path
   */
  public KnowledgeSourceNotFoundException(String path) {
    super(CODE, "No folder or file " + path);
    this.path = path;
  }

  /**
   * The missing path.
   *
   * @return path
   */
  public String getPath() {
    return path;
  }
}
