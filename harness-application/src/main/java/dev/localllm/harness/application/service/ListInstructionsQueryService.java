package dev.localllm.harness.application.service;

import java.util.List;

import dev.localllm.harness.application.dto.query.ListInstructionsCriteria;
import dev.localllm.harness.application.dto.result.InstructionFileResult;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.PromptContext;
import dev.localllm.harness.application.model.PromptMode;
import dev.localllm.harness.application.port.in.ListInstructionsQuery;

/**
 * Lists the rules files the system prompt of the next turn uses.
 */
public class ListInstructionsQueryService implements ListInstructionsQuery {

  private final SystemPromptBuilder systemPromptBuilder;
  private final TurnApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param systemPromptBuilder reads and limits the rules
   * @param mapper converts the files into results
   */
  public ListInstructionsQueryService(
      SystemPromptBuilder systemPromptBuilder, TurnApplicationMapper mapper) {
    this.systemPromptBuilder = systemPromptBuilder;
    this.mapper = mapper;
  }

  @Override
  public List<InstructionFileResult> execute(ListInstructionsCriteria criteria) {
    return mapper.toInstructionFileResults(
        systemPromptBuilder.build(
            new PromptContext(PromptMode.CHAT, criteria.workingDirectory(), false)).instructions());
  }
}
