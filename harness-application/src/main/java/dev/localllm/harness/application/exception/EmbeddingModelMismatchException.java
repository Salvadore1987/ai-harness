package dev.localllm.harness.application.exception;

/**
 * Thrown when a collection was indexed by another embedding model than the active one.
 */
public class EmbeddingModelMismatchException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "200012";

  private final String collection;

  /**
   * Creates the exception.
   *
   * @param collection name of the collection
   * @param collectionModel model the collection was indexed with
   * @param activeModel active embedding model
   */
  public EmbeddingModelMismatchException(String collection, String collectionModel,
      String activeModel) {
    super(CODE, "Collection " + collection + " was indexed with " + collectionModel
        + ", the active embedding model is " + activeModel + ": reindex the collection");
    this.collection = collection;
  }

  /**
   * Name of the collection.
   *
   * @return collection name
   */
  public String getCollection() {
    return collection;
  }
}
