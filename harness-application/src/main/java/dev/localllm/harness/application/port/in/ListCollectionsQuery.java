package dev.localllm.harness.application.port.in;

import java.util.List;

import dev.localllm.harness.application.dto.query.ListCollectionsCriteria;
import dev.localllm.harness.application.dto.result.KnowledgeCollectionResult;

/**
 * Lists the knowledge collections.
 */
public interface ListCollectionsQuery {

  /**
   * Lists the knowledge collections.
   *
   * @param criteria working directory of the session, or none for every collection
   * @return collections, global first, then by project, each in the order they were created
   */
  List<KnowledgeCollectionResult> execute(ListCollectionsCriteria criteria);
}
