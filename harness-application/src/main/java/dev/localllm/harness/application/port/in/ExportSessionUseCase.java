package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.command.ExportSessionCommand;
import dev.localllm.harness.application.dto.result.ExportedSessionResult;

/**
 * Exports a whole stored session as a Markdown document.
 */
public interface ExportSessionUseCase {

  /**
   * Builds the document of a session and writes it to a file if one is requested.
   *
   * @param command session, target file and what to include
   * @return the document and the written file
   */
  ExportedSessionResult execute(ExportSessionCommand command);
}
