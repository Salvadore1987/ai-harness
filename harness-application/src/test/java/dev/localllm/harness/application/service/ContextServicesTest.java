package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.application.dto.command.CompactSessionCommand;
import dev.localllm.harness.application.dto.query.ContextUsageCriteria;
import dev.localllm.harness.application.dto.result.CompactionResult;
import dev.localllm.harness.application.dto.result.ContextSectionResult;
import dev.localllm.harness.application.dto.result.ContextUsageResult;
import dev.localllm.harness.application.dto.result.EngineUsageResult;
import dev.localllm.harness.application.dto.result.InstructionFileResult;
import dev.localllm.harness.application.dto.result.KnowledgeHitResult;
import dev.localllm.harness.application.exception.LlmUnavailableException;
import dev.localllm.harness.application.fixture.FakeAgentEnginePort;
import dev.localllm.harness.application.fixture.FakeApprovalPort;
import dev.localllm.harness.application.fixture.FakeChatModelPort;
import dev.localllm.harness.application.fixture.FakeInstructionsPort;
import dev.localllm.harness.application.fixture.FakeProviderCatalogPort;
import dev.localllm.harness.application.fixture.FakeSessionCatalogPort;
import dev.localllm.harness.application.fixture.FakeToolExecutorPort;
import dev.localllm.harness.application.fixture.FixedContextBudgetPort;
import dev.localllm.harness.application.fixture.InMemoryConversationPort;
import dev.localllm.harness.application.fixture.InMemoryKnowledgeCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryMemoryPort;
import dev.localllm.harness.application.fixture.InMemorySessionSettingsPort;
import dev.localllm.harness.application.fixture.InMemorySkillCatalogPort;
import dev.localllm.harness.application.fixture.RecordingTurnOutputPort;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.AgentEngineRequest;
import dev.localllm.harness.application.model.ChatChunk;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.ChatRequest;
import dev.localllm.harness.application.model.CompactionOutcome;
import dev.localllm.harness.application.model.ContextPolicy;
import dev.localllm.harness.application.model.ContextUsage;
import dev.localllm.harness.application.model.EngineUsage;
import dev.localllm.harness.application.model.InstructionScope;
import dev.localllm.harness.application.model.PromptMode;
import dev.localllm.harness.application.model.PromptPolicy;
import dev.localllm.harness.application.model.PromptSectionKind;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ProviderState;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.TurnStatus;

import static org.assertj.core.api.Assertions.assertThat;

class ContextServicesTest {

  private final InMemoryMemoryPort memory = new InMemoryMemoryPort();
  private final MemoryCatalog memoryCatalog = memory.catalog();

  private static final Path CWD = Path.of("/work/project");
  private static final ProviderId PROVIDER = ProviderId.OLLAMA;
  private static final ProviderId CLAUDE_CODE = FakeProviderCatalogPort.CLAUDE_CODE.provider();
  private static final String MODEL = "qwen3.5:27b";
  private static final ContextPolicy POLICY = new ContextPolicy(0.8, 0.01, 4.0);

  private final TurnApplicationMapper mapper = Mappers.getMapper(TurnApplicationMapper.class);
  private final SessionId sessionId = SessionId.newId();
  private final InMemoryConversationPort conversation = new InMemoryConversationPort();
  private final FakeChatModelPort chatModel = new FakeChatModelPort();
  private final FakeAgentEnginePort engine = new FakeAgentEnginePort();
  private final FixedContextBudgetPort budget = new FixedContextBudgetPort(1000);
  private final ContextMeter meter = new ContextMeter(budget, POLICY);
  private final ConversationCompactor compactor =
      new ConversationCompactor(conversation, chatModel, meter);

  @Test
  void estimateTokens_WithMessages_DividesCharsAndAddsOverheadPerMessage() {
    // Arrange
    List<ChatMessage> messages = List.of(
        new ChatMessage(Role.USER, "a".repeat(40)), new ChatMessage(Role.ASSISTANT, "b".repeat(2)));

    // Act
    int tokens = meter.estimateTokens(messages);

    // Assert
    assertThat(tokens).isEqualTo(11 + 2 * 4);
  }

  @Test
  void measure_WithBudget_ReportsPercentAndThreshold() {
    // Arrange
    List<ChatMessage> messages = List.of(new ChatMessage(Role.USER, "a".repeat(3184)));

    // Act
    ContextUsage usage = meter.measure(messages, PROVIDER, MODEL);

    // Assert
    assertThat(usage).isEqualTo(new ContextUsage(800, 1000, 80));
    assertThat(meter.isOverThreshold(usage)).isTrue();
    assertThat(meter.isOverThreshold(new ContextUsage(799, 1000, 79))).isFalse();
  }

  @Test
  void compact_WithLongHistory_SummarizesOlderMessagesAndKeepsLastOnes() {
    // Arrange
    seed("q1", "a1", "q2", "a2", "q3", "a3");
    chatModel.respondWith(new ChatChunk.Content("  summary of q1-q2  "));

    // Act
    CompactionOutcome outcome = compactor.compact(sessionId, PROVIDER, MODEL);

    // Assert
    assertThat(conversation.history(sessionId)).containsExactly(
        new ChatMessage(Role.SYSTEM, "summary of q1-q2"),
        new ChatMessage(Role.USER, "q3"),
        new ChatMessage(Role.ASSISTANT, "a3"));
    assertThat(outcome.compacted()).isTrue();
    assertThat(outcome.summarized()).isTrue();
    assertThat(outcome.tokensAfter()).isLessThan(outcome.tokensBefore());
  }

  @Test
  void compact_SummaryRequest_SendsTranscriptWithoutThinking() {
    // Arrange
    seed("q1", "a1", "q2", "a2");
    chatModel.respondWith(new ChatChunk.Content("s"));

    // Act
    compactor.compact(sessionId, PROVIDER, MODEL);

    // Assert
    ChatRequest request = chatModel.requests().getFirst();
    assertThat(request.thinkingEnabled()).isFalse();
    assertThat(request.messages().getFirst().role()).isEqualTo(Role.SYSTEM);
    assertThat(request.messages().getLast().content()).isEqualTo("user: q1\n\nassistant: a1");
  }

  @Test
  void compact_WhenModelFails_DropsOlderMessagesWithoutSummary() {
    // Arrange
    seed("q1", "a1", "q2", "a2");
    chatModel.failWith(new LlmUnavailableException(ProviderId.OLLAMA, ProviderKind.OLLAMA, "http://localhost:11434",
        new IllegalStateException("down")));

    // Act
    CompactionOutcome outcome = compactor.compact(sessionId, PROVIDER, MODEL);

    // Assert
    assertThat(outcome.summarized()).isFalse();
    assertThat(conversation.history(sessionId)).extracting(ChatMessage::content)
        .containsExactly("q2", "a2");
  }

  @Test
  void compact_WhenSummaryIsCancelled_DropsOlderMessagesWithoutSummary() {
    // Arrange
    seed("q1", "a1", "q2", "a2");
    chatModel.respondWith(new ChatChunk.Content("part")).endWith(TurnStatus.CANCELLED);

    // Act
    CompactionOutcome outcome = compactor.compact(sessionId, PROVIDER, MODEL);

    // Assert
    assertThat(outcome.summarized()).isFalse();
    assertThat(conversation.history(sessionId)).hasSize(2);
  }

  @Test
  void compact_WithShortHistory_ChangesNothing() {
    // Arrange
    seed("q1", "a1");

    // Act
    CompactionResult result = new CompactSessionService(compactor, engineTurn(), mapper)
        .execute(new CompactSessionCommand(sessionId, PROVIDER, MODEL, CWD));

    // Assert
    assertThat(result.compacted()).isFalse();
    assertThat(chatModel.requests()).isEmpty();
  }

  @Test
  void compact_WithLargeOldAttachment_SendsFileReferenceInsteadOfContent() {
    // Arrange
    conversation.append(sessionId, new ChatMessage(Role.USER,
        "look at @Calc.java\n\n<file path=\"Calc.java\">\n" + "x".repeat(2000) + "\n</file>"));
    seed("a1", "q2", "a2");
    chatModel.respondWith(new ChatChunk.Content("s"));

    // Act
    CompactionOutcome outcome = compactor.compact(sessionId, PROVIDER, MODEL);

    // Assert
    String transcript = chatModel.requests().getFirst().messages().getLast().content();
    assertThat(transcript).startsWith("user: look at @Calc.java\n\n@Calc.java")
        .doesNotContain("xxx");
    assertThat(outcome.tokensAfter()).isLessThan(outcome.tokensBefore() / 10);
  }

  @Test
  void compact_WithLongLastMessage_KeepsNothingVerbatim() {
    // Arrange
    seed("q1", "a1", "q2", "a".repeat(400));
    chatModel.respondWith(new ChatChunk.Content("s"));

    // Act
    compactor.compact(sessionId, PROVIDER, MODEL);

    // Assert
    assertThat(conversation.history(sessionId))
        .containsExactly(new ChatMessage(Role.SYSTEM, "s"));
  }

  @Test
  void compact_WhenTailWouldStartWithToolResult_MovesResultToSummary() {
    // Arrange
    ToolCall call = new ToolCall("c1", "read_file", "{\"path\":\"A.java\"}");
    conversation.append(sessionId, new ChatMessage(Role.USER, "q".repeat(40)));
    conversation.append(sessionId, ChatMessage.assistant("a".repeat(40), List.of(call)));
    conversation.append(sessionId, ChatMessage.toolResult(
        new ToolResult("c1", "read_file", "r", false, false, Duration.ZERO)));
    conversation.append(sessionId, new ChatMessage(Role.ASSISTANT, "d"));
    chatModel.respondWith(new ChatChunk.Content("s"));

    // Act
    compactor.compact(sessionId, PROVIDER, MODEL);

    // Assert
    assertThat(conversation.history(sessionId)).extracting(ChatMessage::role)
        .containsExactly(Role.SYSTEM, Role.ASSISTANT);
    assertThat(chatModel.requests().getFirst().messages().getLast().content())
        .contains("[called read_file {\"path\":\"A.java\"}]")
        .contains("tool_result read_file: r");
  }

  @Test
  void compactIfNeeded_BelowThreshold_ReturnsEmpty() {
    // Arrange
    seed("q1", "a1");

    // Act
    Optional<CompactionOutcome> outcome = compactor.compactIfNeeded(sessionId, PROVIDER, MODEL);

    // Assert
    assertThat(outcome).isEmpty();
  }

  @Test
  void contextUsage_ForSession_MeasuresItsHistory() {
    // Arrange
    seed("a".repeat(396));
    GetContextUsageQueryService service = new GetContextUsageQueryService(conversation, meter,
        new SystemPromptBuilder(new FakeInstructionsPort(), memoryCatalog,
            new InMemorySkillCatalogPort().catalog(),
            new InMemoryKnowledgeCatalogPort().catalog(),
            criteria -> List.of(), new PromptPolicy(8000, 4000, 4000, 4000)), engineTurn(), mapper);

    // Act
    ContextUsageResult result = service.execute(
        new ContextUsageCriteria(sessionId, CWD, PromptMode.CHAT, PROVIDER, MODEL,
            true, true, false));

    // Assert
    assertThat(result).isEqualTo(new ContextUsageResult(103, 1000, 10,
        List.of(new ContextSectionResult(PromptSectionKind.HISTORY, 103)), List.of(), null));
  }

  @Test
  void contextUsage_AgentWithEmptyHistory_HasNoHistoryTokens() {
    // Arrange
    GetContextUsageQueryService service = new GetContextUsageQueryService(conversation, meter,
        new SystemPromptBuilder(new FakeInstructionsPort(), memoryCatalog,
            new InMemorySkillCatalogPort().catalog(),
            new InMemoryKnowledgeCatalogPort().catalog(),
            criteria -> List.of(), new PromptPolicy(8000, 4000, 4000, 4000)), engineTurn(), mapper);

    // Act
    ContextUsageResult result = service.execute(
        new ContextUsageCriteria(sessionId, CWD, PromptMode.AGENT, PROVIDER, MODEL,
            false, true, false));

    // Assert
    assertThat(result.sections()).last()
        .isEqualTo(new ContextSectionResult(PromptSectionKind.HISTORY, 0));
    assertThat(result.sections().getFirst().tokens()).isEqualTo(result.usedTokens());
  }

  @Test
  void contextUsage_AgentWithRules_SplitsTokensBetweenSections() {
    // Arrange
    seed("a".repeat(396));
    FakeInstructionsPort instructions = new FakeInstructionsPort().withProject(CWD, "r".repeat(40));
    GetContextUsageQueryService service = new GetContextUsageQueryService(conversation, meter,
        new SystemPromptBuilder(instructions, memoryCatalog,
            new InMemorySkillCatalogPort().catalog(),
            new InMemoryKnowledgeCatalogPort().catalog(),
            criteria -> List.of(), new PromptPolicy(8000, 4000, 4000, 4000)), engineTurn(), mapper);

    // Act
    ContextUsageResult result = service.execute(
        new ContextUsageCriteria(sessionId, CWD, PromptMode.AGENT, PROVIDER, MODEL,
            false, true, false));

    // Assert
    assertThat(result.sections()).extracting(ContextSectionResult::kind).containsExactly(
        PromptSectionKind.BASE, PromptSectionKind.INSTRUCTIONS, PromptSectionKind.HISTORY);
    assertThat(result.sections()).allSatisfy(section -> assertThat(section.tokens()).isPositive());
    assertThat(result.sections().stream().mapToInt(ContextSectionResult::tokens).sum())
        .isEqualTo(result.usedTokens());
    assertThat(result.instructions()).containsExactly(new InstructionFileResult(
        InstructionScope.PROJECT, CWD.resolve("INIT.md"), 40, false));
  }

  @Test
  void contextUsage_ModelWithoutTools_CountsFragmentsOfTheLastQuestion() {
    // Arrange
    conversation.append(sessionId, new ChatMessage(Role.USER, "first"));
    conversation.append(sessionId, new ChatMessage(Role.ASSISTANT, "answer"));
    conversation.append(sessionId, new ChatMessage(Role.USER, "last"));
    conversation.append(sessionId, new ChatMessage(Role.ASSISTANT, "answer"));
    List<String> queries = new ArrayList<>();
    GetContextUsageQueryService service = new GetContextUsageQueryService(conversation, meter,
        new SystemPromptBuilder(new FakeInstructionsPort(), memoryCatalog,
            new InMemorySkillCatalogPort().catalog(),
            new InMemoryKnowledgeCatalogPort().catalog(), criteria -> {
              queries.add(criteria.query());
              return List.of(
                  new KnowledgeHitResult("docs", "/docs/a.md", 1, 3, null, 0.9, "text"));
            }, new PromptPolicy(8000, 4000, 4000, 4000)), engineTurn(), mapper);

    // Act
    ContextUsageResult result = service.execute(new ContextUsageCriteria(
        sessionId, CWD, PromptMode.CHAT, PROVIDER, MODEL, false, true, false));

    // Assert
    assertThat(result.sections()).extracting(ContextSectionResult::kind)
        .containsExactly(PromptSectionKind.KNOWLEDGE, PromptSectionKind.HISTORY);
    assertThat(queries).containsOnly("last");
  }

  @Test
  void contextUsage_AgentWithSkillsAndMemory_CountsBothSectionsWithoutToolSupportFlag() {
    // Arrange
    InMemorySkillCatalogPort skills =
        new InMemorySkillCatalogPort().global("review", "Review a change", "Шаги");
    GetContextUsageQueryService service = new GetContextUsageQueryService(conversation, meter,
        new SystemPromptBuilder(new FakeInstructionsPort(), memoryCatalog, skills.catalog(),
            new InMemoryKnowledgeCatalogPort().catalog(),
            criteria -> List.of(), new PromptPolicy(8000, 4000, 4000, 4000)), engineTurn(), mapper);

    // Act
    ContextUsageResult result = service.execute(
        new ContextUsageCriteria(sessionId, CWD, PromptMode.AGENT, PROVIDER, MODEL,
            true, true, false));

    // Assert
    assertThat(result.sections()).extracting(ContextSectionResult::kind).containsExactly(
        PromptSectionKind.BASE, PromptSectionKind.SKILLS, PromptSectionKind.MEMORY,
        PromptSectionKind.HISTORY);
  }

  @Test
  void compact_EngineProvider_AsksTheEngineAndKeepsTheHistoryOfTheHarness() {
    // Arrange
    conversation.append(sessionId, new ChatMessage(Role.USER, "q1"));
    conversation.append(sessionId, ChatMessage.assistant("a1", List.of(),
        new ProviderState(CLAUDE_CODE, "cc-session-1")));
    engine.compactWith(new CompactionOutcome(true, true, 52_000, 4_100));

    // Act
    CompactionResult result = new CompactSessionService(compactor, engineTurn(), mapper)
        .execute(new CompactSessionCommand(sessionId, CLAUDE_CODE, "opus", CWD));

    // Assert
    assertThat(result).isEqualTo(new CompactionResult(true, true, 52_000, 4_100));
    AgentEngineRequest request = engine.compactions().getFirst();
    assertThat(request.text()).isEqualTo("/compact");
    assertThat(request.workingDirectory()).isEqualTo(CWD);
    assertThat(request.model()).isEqualTo("opus");
    assertThat(request.mode()).isEqualTo(PromptMode.CHAT);
    assertThat(request.engineState()).isEqualTo(new ProviderState(CLAUDE_CODE, "cc-session-1"));
    assertThat(chatModel.requests()).isEmpty();
    assertThat(conversation.history(sessionId)).hasSize(2);
  }

  @Test
  void compact_StandardProvider_NeverAsksTheEngine() {
    // Arrange
    seed("q1", "a1");

    // Act
    new CompactSessionService(compactor, engineTurn(), mapper)
        .execute(new CompactSessionCommand(sessionId, PROVIDER, MODEL, CWD));

    // Assert
    assertThat(engine.compactions()).isEmpty();
  }

  @Test
  void contextUsage_EngineReportedTheLastTurn_TakesItsTokensAndWindow() {
    // Arrange
    seed("a".repeat(396));
    engine.reportUsage(sessionId,
        new EngineUsage(CLAUDE_CODE, "claude-opus-5-5", 250_000, 1_000_000, 64_000, 0.42));
    GetContextUsageQueryService service = new GetContextUsageQueryService(conversation, meter,
        new SystemPromptBuilder(new FakeInstructionsPort(), memoryCatalog,
            new InMemorySkillCatalogPort().catalog(),
            new InMemoryKnowledgeCatalogPort().catalog(),
            criteria -> List.of(), new PromptPolicy(8000, 4000, 4000, 4000)), engineTurn(), mapper);

    // Act
    ContextUsageResult result = service.execute(new ContextUsageCriteria(
        sessionId, CWD, PromptMode.CHAT, CLAUDE_CODE, "opus", true, true, false));

    // Assert
    assertThat(result.usedTokens()).isEqualTo(250_000);
    assertThat(result.budgetTokens()).isEqualTo(1_000_000);
    assertThat(result.percent()).isEqualTo(25);
    assertThat(result.engine())
        .isEqualTo(new EngineUsageResult("claude-opus-5-5", 1_000_000, 64_000, 0.42));
  }

  @Test
  void contextUsage_EngineProviderBeforeItsFirstTurn_Estimates() {
    // Arrange
    seed("a".repeat(396));
    GetContextUsageQueryService service = new GetContextUsageQueryService(conversation, meter,
        new SystemPromptBuilder(new FakeInstructionsPort(), memoryCatalog,
            new InMemorySkillCatalogPort().catalog(),
            new InMemoryKnowledgeCatalogPort().catalog(),
            criteria -> List.of(), new PromptPolicy(8000, 4000, 4000, 4000)), engineTurn(), mapper);

    // Act
    ContextUsageResult result = service.execute(new ContextUsageCriteria(
        sessionId, CWD, PromptMode.CHAT, CLAUDE_CODE, "opus", true, true, false));

    // Assert
    assertThat(result.usedTokens()).isEqualTo(103);
    assertThat(result.engine()).isNull();
  }

  @Test
  void contextUsage_SessionSwitchedToAStandardProvider_IgnoresTheEngine() {
    // Arrange
    seed("a".repeat(396));
    engine.reportUsage(sessionId,
        new EngineUsage(CLAUDE_CODE, "claude-opus-5-5", 250_000, 1_000_000, 64_000, 0.42));
    GetContextUsageQueryService service = new GetContextUsageQueryService(conversation, meter,
        new SystemPromptBuilder(new FakeInstructionsPort(), memoryCatalog,
            new InMemorySkillCatalogPort().catalog(),
            new InMemoryKnowledgeCatalogPort().catalog(),
            criteria -> List.of(), new PromptPolicy(8000, 4000, 4000, 4000)), engineTurn(), mapper);

    // Act
    ContextUsageResult result = service.execute(
        new ContextUsageCriteria(sessionId, CWD, PromptMode.CHAT, PROVIDER, MODEL,
            true, true, false));

    // Assert
    assertThat(result.usedTokens()).isEqualTo(103);
    assertThat(result.engine()).isNull();
  }

  private AgentEngineTurn engineTurn() {
    return new AgentEngineTurn(
        new FakeProviderCatalogPort(FakeProviderCatalogPort.OLLAMA,
            FakeProviderCatalogPort.CLAUDE_CODE),
        engine, conversation,
        new SessionRegistrar(new FakeSessionCatalogPort(), new InMemorySessionSettingsPort(),
            new InMemorySessionSettingsPort(), Clock.systemUTC()),
        FakeApprovalPort.consentingGuard(new FakeToolExecutorPort(), new TurnCancellation()),
        new RecordingTurnOutputPort(),
        new SystemPromptBuilder(new FakeInstructionsPort(), memoryCatalog,
            new InMemorySkillCatalogPort().catalog(), new InMemoryKnowledgeCatalogPort().catalog(),
            criteria -> List.of(), new PromptPolicy(8000, 4000, 4000, 4000)),
        new TurnCancellation(), mapper);
  }

  private void seed(String... contents) {
    for (int i = 0; i < contents.length; i++) {
      conversation.append(sessionId,
          new ChatMessage(i % 2 == 0 ? Role.USER : Role.ASSISTANT, contents[i]));
    }
  }
}
