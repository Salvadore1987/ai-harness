package dev.localllm.harness.application.port.in;

import java.util.List;

import dev.localllm.harness.application.dto.query.ListInstructionsCriteria;
import dev.localllm.harness.application.dto.result.InstructionFileResult;

/**
 * Lists the {@code INIT.md} rules files that apply in a directory.
 */
public interface ListInstructionsQuery {

  /**
   * Reads the rules files as the next turn would use them.
   *
   * @param criteria directory of the session
   * @return rules files, the global file first; empty if there are none
   */
  List<InstructionFileResult> execute(ListInstructionsCriteria criteria);
}
