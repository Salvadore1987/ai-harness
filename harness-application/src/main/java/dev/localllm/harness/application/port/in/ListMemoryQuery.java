package dev.localllm.harness.application.port.in;

import java.util.List;

import dev.localllm.harness.application.dto.query.ListMemoryCriteria;
import dev.localllm.harness.application.dto.result.MemoryEntryResult;

/**
 * Lists memory entries.
 */
public interface ListMemoryQuery {

  /**
   * Lists the entries a session sees, or the whole memory.
   *
   * @param criteria working directory of the session, or none for the whole memory
   * @return entries, global first, then by project, each in the order they were saved
   */
  List<MemoryEntryResult> execute(ListMemoryCriteria criteria);
}
