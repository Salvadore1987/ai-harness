package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.command.ExportMemoryCommand;
import dev.localllm.harness.application.dto.result.ExportedMemoryResult;

/**
 * Exports the long-term memory to Markdown.
 */
public interface ExportMemoryUseCase {

  /**
   * Builds the document and writes it to a file if one is requested.
   *
   * @param command which memory and where to write
   * @return the document and the written file
   */
  ExportedMemoryResult execute(ExportMemoryCommand command);
}
