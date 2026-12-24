package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.query.DescribeAgentsCriteria;
import dev.localllm.harness.application.dto.result.AgentsDocumentResult;

/**
 * Describes the agents a directory sees in one document, for reading only.
 */
public interface DescribeAgentsQuery {

  /**
   * Describes the agents, the overridden ones left out.
   *
   * @param criteria the directory and the file to write
   * @return the document and the written file
   * @throws dev.localllm.harness.application.exception.ExportFileExistsException if the file
   *     exists and is not to be replaced
   */
  AgentsDocumentResult execute(DescribeAgentsCriteria criteria);
}
