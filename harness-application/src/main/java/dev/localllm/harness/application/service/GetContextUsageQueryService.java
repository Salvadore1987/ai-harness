package dev.localllm.harness.application.service;

import java.util.ArrayList;
import java.util.List;

import dev.localllm.harness.application.dto.query.ContextUsageCriteria;
import dev.localllm.harness.application.dto.result.ContextSectionResult;
import dev.localllm.harness.application.dto.result.ContextUsageResult;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.ContextUsage;
import dev.localllm.harness.application.model.PromptContext;
import dev.localllm.harness.application.model.PromptMode;
import dev.localllm.harness.application.model.PromptSection;
import dev.localllm.harness.application.model.PromptSectionKind;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.SystemPrompt;
import dev.localllm.harness.application.port.in.GetContextUsageQuery;
import dev.localllm.harness.application.port.out.ConversationPort;

/**
 * Estimates how much of the context window the next request takes: the system prompt of the
 * mode with the rules files, and the stored history.
 *
 * <p>The overhead of the system message is counted in its first section, so that an empty
 * history takes no tokens.
 */
public class GetContextUsageQueryService implements GetContextUsageQuery {

  private final ConversationPort conversationPort;
  private final ContextMeter contextMeter;
  private final SystemPromptBuilder systemPromptBuilder;
  private final TurnApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param conversationPort stored history
   * @param contextMeter estimates tokens against the context window
   * @param systemPromptBuilder builds the system prompt of the next turn
   * @param mapper converts the measurement into the result
   */
  public GetContextUsageQueryService(ConversationPort conversationPort,
      ContextMeter contextMeter, SystemPromptBuilder systemPromptBuilder,
      TurnApplicationMapper mapper) {
    this.conversationPort = conversationPort;
    this.contextMeter = contextMeter;
    this.systemPromptBuilder = systemPromptBuilder;
    this.mapper = mapper;
  }

  @Override
  public ContextUsageResult execute(ContextUsageCriteria criteria) {
    boolean toolsSupported = criteria.mode() == PromptMode.AGENT || criteria.toolsSupported();
    PromptContext context = new PromptContext(criteria.mode(), criteria.workingDirectory(),
        criteria.memoryEnabled(),
        TurnTools.offersMemoryTools(criteria.memoryEnabled(), toolsSupported), toolsSupported);
    SystemPrompt prompt = systemPromptBuilder.build(context);
    List<ChatMessage> messages = systemPromptBuilder.requestMessages(
        context, conversationPort.history(criteria.sessionId()));
    ContextUsage usage = contextMeter.measure(messages, criteria.provider(), criteria.model());
    List<ContextSectionResult> sections = new ArrayList<>();
    int promptTokens = 0;
    for (PromptSection section : prompt.sections()) {
      int tokens = sections.isEmpty()
          ? contextMeter.estimateTokens(new ChatMessage(Role.SYSTEM, section.text()))
          : contextMeter.estimateTokens(section.text());
      sections.add(mapper.toContextSectionResult(section.kind(), tokens));
      promptTokens += tokens;
    }
    sections.add(mapper.toContextSectionResult(
        PromptSectionKind.HISTORY, Math.max(usage.usedTokens() - promptTokens, 0)));
    return mapper.toContextUsageResult(usage, sections,
        mapper.toInstructionFileResults(prompt.instructions()));
  }
}
