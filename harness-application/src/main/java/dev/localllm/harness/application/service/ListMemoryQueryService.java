package dev.localllm.harness.application.service;

import java.util.List;

import dev.localllm.harness.application.dto.query.ListMemoryCriteria;
import dev.localllm.harness.application.dto.result.MemoryEntryResult;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.port.in.ListMemoryQuery;

/**
 * Lists the memory a session sees, or the whole memory.
 */
public class ListMemoryQueryService implements ListMemoryQuery {

  private final MemoryCatalog memoryCatalog;
  private final TurnApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param memoryCatalog selects the entries
   * @param mapper builds the results
   */
  public ListMemoryQueryService(MemoryCatalog memoryCatalog, TurnApplicationMapper mapper) {
    this.memoryCatalog = memoryCatalog;
    this.mapper = mapper;
  }

  @Override
  public List<MemoryEntryResult> execute(ListMemoryCriteria criteria) {
    return mapper.toMemoryEntryResults(memoryCatalog.withAgents(criteria.workingDirectory()));
  }
}
