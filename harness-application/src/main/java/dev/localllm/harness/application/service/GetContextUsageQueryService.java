package dev.localllm.harness.application.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.dto.query.ContextUsageCriteria;
import dev.localllm.harness.application.dto.result.ContextSectionResult;
import dev.localllm.harness.application.dto.result.ContextUsageResult;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.ContextUsage;
import dev.localllm.harness.application.model.EngineUsage;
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
 * history takes no tokens. For a provider that drives the agent loop the used tokens and the
 * window are those its engine reported with the last turn, when there is one in this run.
 */
public class GetContextUsageQueryService implements GetContextUsageQuery {

  private final ConversationPort conversationPort;
  private final ContextMeter contextMeter;
  private final SystemPromptBuilder systemPromptBuilder;
  private final AgentEngineTurn engineTurn;
  private final TurnApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param conversationPort stored history
   * @param contextMeter estimates tokens against the context window
   * @param systemPromptBuilder builds the system prompt of the next turn
   * @param engineTurn tells what the agent engine of the provider reported
   * @param mapper converts the measurement into the result
   */
  public GetContextUsageQueryService(ConversationPort conversationPort,
      ContextMeter contextMeter, SystemPromptBuilder systemPromptBuilder,
      AgentEngineTurn engineTurn, TurnApplicationMapper mapper) {
    this.conversationPort = conversationPort;
    this.contextMeter = contextMeter;
    this.systemPromptBuilder = systemPromptBuilder;
    this.engineTurn = engineTurn;
    this.mapper = mapper;
  }

  @Override
  public ContextUsageResult execute(ContextUsageCriteria criteria) {
    boolean toolsSupported = criteria.mode() == PromptMode.AGENT || criteria.toolsSupported();
    List<ChatMessage> history = conversationPort.history(criteria.sessionId());
    PromptContext context = new PromptContext(criteria.mode(), criteria.workingDirectory(),
        criteria.memoryEnabled(),
        TurnTools.offersMemoryTools(criteria.memoryEnabled(), toolsSupported), toolsSupported,
        // shortcut: the plan instruction (~100 tokens) is not counted, add the permission mode
        // to the criteria if the estimate has to be exact.
        criteria.knowledgeEnabled() && toolsSupported, false,
        criteria.knowledgeEnabled() && !toolsSupported ? lastQuestion(history) : null,
        // The memory takes up to the same limit whichever entries are picked.
        null);
    SystemPrompt prompt = systemPromptBuilder.build(context);
    List<ChatMessage> messages = systemPromptBuilder.requestMessages(context, history);
    Optional<EngineUsage> engine = engineTurn.usage(criteria.sessionId(), criteria.provider());
    ContextUsage usage = engine.map(GetContextUsageQueryService::toContextUsage)
        .orElseGet(() -> contextMeter.measure(messages, criteria.provider(), criteria.model()));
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
        mapper.toInstructionFileResults(prompt.instructions()),
        engine.map(mapper::toEngineUsageResult).orElse(null));
  }

  /** The next question is unknown, so the fragments are estimated by those of the last one. */
  private static @Nullable String lastQuestion(List<ChatMessage> history) {
    return history.reversed().stream().filter(message -> message.role() == Role.USER)
        .findFirst().map(ChatMessage::content).orElse(null);
  }

  /** The counters of the engine; the window is the one of the model the engine used. */
  private static ContextUsage toContextUsage(EngineUsage engine) {
    int percent = engine.contextWindow() <= 0
        ? 0 : (int) (100L * engine.usedTokens() / engine.contextWindow());
    return new ContextUsage(engine.usedTokens(), engine.contextWindow(), percent);
  }
}
