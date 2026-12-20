package dev.localllm.harness.application.exception;

/**
 * Thrown when no knowledge collection has the requested name.
 */
public class CollectionNotFoundException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "300012";

  private final String name;

  /**
   * Creates the exception.
   *
   * @param name requested name
   */
  public CollectionNotFoundException(String name) {
    super(CODE, "No knowledge collection named " + name);
    this.name = name;
  }

  /**
   * Requested name.
   *
   * @return collection name
   */
  public String getName() {
    return name;
  }
}
