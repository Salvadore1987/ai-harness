package dev.localllm.harness.application.exception;

/**
 * Thrown when a collection is indexed or exported while it is being indexed.
 */
public class IndexingInProgressException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "200014";

  /**
   * Creates the exception.
   *
   * @param collection name of the collection
   */
  public IndexingInProgressException(String collection) {
    super(CODE, "Collection " + collection + " is being indexed, wait or cancel the indexing");
  }
}
