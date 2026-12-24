package dev.localllm.harness.application.exception;

/**
 * Thrown when an export would replace an existing file.
 */
public class ExportFileExistsException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "200028";

  /**
   * Creates the exception.
   *
   * @param file the existing file
   */
  public ExportFileExistsException(String file) {
    super(CODE, file);
  }
}
