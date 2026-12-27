package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.application.dto.command.SendMessageCommand;
import dev.localllm.harness.application.dto.result.KnowledgeHitResult;
import dev.localllm.harness.application.dto.result.TurnResult;
import dev.localllm.harness.application.exception.LlmUnavailableException;
import dev.localllm.harness.application.fixture.FakeAgentEnginePort;
import dev.localllm.harness.application.fixture.FakeApprovalPort;
import dev.localllm.harness.application.fixture.FakeChatModelPort;
import dev.localllm.harness.application.fixture.FakeInstructionsPort;
import dev.localllm.harness.application.fixture.FakeProviderCatalogPort;
import dev.localllm.harness.application.fixture.FakeSessionCatalogPort;
import dev.localllm.harness.application.fixture.FakeToolExecutorPort;
import dev.localllm.harness.application.fixture.FixedContextBudgetPort;
import dev.localllm.harness.application.fixture.InMemoryAgentCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryConversationPort;
import dev.localllm.harness.application.fixture.InMemoryKnowledgeCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryMemoryPort;
import dev.localllm.harness.application.fixture.InMemorySessionSettingsPort;
import dev.localllm.harness.application.fixture.InMemorySkillCatalogPort;
import dev.localllm.harness.application.fixture.RecordingTurnOutputPort;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.AgentPolicy;
import dev.localllm.harness.application.model.ChatChunk;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.ChatRequest;
import dev.localllm.harness.application.model.ContextPolicy;
import dev.localllm.harness.application.model.MemoryEntry;
import dev.localllm.harness.application.model.MemoryId;
import dev.localllm.harness.application.model.MemoryScope;
import dev.localllm.harness.application.model.PromptPolicy;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.SessionInfo;
import dev.localllm.harness.application.model.TokenUsage;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.model.TurnStatus;
import dev.localllm.harness.application.port.in.ForgetModelMemoryUseCase;
import dev.localllm.harness.application.port.in.LoadSkillQuery;
import dev.localllm.harness.application.port.in.SaveModelMemoryUseCase;
import dev.localllm.harness.application.port.in.SearchKnowledgeQuery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

class SendMessageServiceTest {

  private static final String MODEL = "qwen3.5:27b";
  private static final Path CWD = Path.of("/work/project");
  private static final Instant NOW = Instant.parse("2026-10-29T10:00:00Z");
  private static final ContextPolicy POLICY = new ContextPolicy(0.8, 0.25, 4.0);

  private final SessionId sessionId = SessionId.newId();
  private final InMemoryConversationPort conversation = new InMemoryConversationPort();
  private final FakeChatModelPort chatModel = new FakeChatModelPort();
  private final RecordingTurnOutputPort output = new RecordingTurnOutputPort();
  private final FakeSessionCatalogPort catalog = new FakeSessionCatalogPort();
  private final FixedContextBudgetPort budget = new FixedContextBudgetPort(65536);
  private final FakeInstructionsPort instructions = new FakeInstructionsPort();
  private final InMemorySessionSettingsPort settings = new InMemorySessionSettingsPort();
  private final FakeToolExecutorPort tools = new FakeToolExecutorPort("read_file",
      SaveModelMemoryUseCase.TOOL_NAME, ForgetModelMemoryUseCase.TOOL_NAME,
      LoadSkillQuery.TOOL_NAME, SearchKnowledgeQuery.TOOL_NAME);
  private final InMemorySkillCatalogPort skills = new InMemorySkillCatalogPort();
  private final InMemoryKnowledgeCatalogPort knowledge = new InMemoryKnowledgeCatalogPort();
  private final List<KnowledgeHitResult> hits = new ArrayList<>();
  private final SearchKnowledgeQuery search = criteria -> List.copyOf(hits);
  private final InMemoryMemoryPort memory = new InMemoryMemoryPort();
  private final MemoryCatalog memoryCatalog = memory.catalog();
  private SendMessageService service;

  @BeforeEach
  void setUp() {
    ContextMeter meter = new ContextMeter(budget, POLICY);
    service = new SendMessageService(conversation,
        new SessionRegistrar(catalog, settings, settings,
            Clock.fixed(NOW, ZoneOffset.UTC)), chatModel,
        output,
        new ConversationCompactor(conversation, chatModel, meter),
        new SystemPromptBuilder(instructions, memoryCatalog,
            skills.catalog(), knowledge.catalog(),
            search, new PromptPolicy(8000, 4000, 4000, 4000)),
        new ToolLoop(conversation,
            new SessionRegistrar(catalog, settings, settings,
            Clock.fixed(NOW, ZoneOffset.UTC)), chatModel,
            FakeApprovalPort.consentingGuard(tools, new TurnCancellation()),
            output, new ConversationCompactor(conversation, chatModel, meter),
            new SystemPromptBuilder(instructions, memoryCatalog,
            skills.catalog(), knowledge.catalog(),
            search, new PromptPolicy(8000, 4000, 4000, 4000)),
            new TurnCancellation(), new AgentPolicy(5, 2),
            Mappers.getMapper(TurnApplicationMapper.class)),
        new AgentEngineTurn(new FakeProviderCatalogPort(), new FakeAgentEnginePort(),
            conversation,
            new SessionRegistrar(catalog, settings, settings,
            Clock.fixed(NOW, ZoneOffset.UTC)),
            FakeApprovalPort.consentingGuard(tools, new TurnCancellation()),
            output, new SystemPromptBuilder(instructions, memoryCatalog,
            skills.catalog(), knowledge.catalog(),
            search, new PromptPolicy(8000, 4000, 4000, 4000)),
            new TurnCancellation(), Mappers.getMapper(TurnApplicationMapper.class)),
        new TurnTools(tools, skills.catalog(),
            knowledge.catalog(), output,
            new InMemoryAgentCatalogPort().tool()),
        Mappers.getMapper(TurnApplicationMapper.class));
  }

  @Test
  void execute_WithAnswer_StoresUserAndAssistantMessages() {
    // Arrange
    chatModel.respondWith(new ChatChunk.Content("Hello"), new ChatChunk.Content(" there"));

    // Act
    service.execute(command("Hi", true));

    // Assert
    assertThat(conversation.history(sessionId)).containsExactly(
        new ChatMessage(Role.USER, "Hi"),
        new ChatMessage(Role.ASSISTANT, "Hello there"));
  }

  @Test
  void execute_WithThinkingChunks_PresentsThinkingButDoesNotStoreIt() {
    // Arrange
    chatModel.respondWith(
        new ChatChunk.Thinking("Let me think"),
        new ChatChunk.Content("42"));

    // Act
    service.execute(command("Answer?", true));

    // Assert
    assertThat(output.thinking()).containsExactly("Let me think");
    assertThat(output.content()).containsExactly("42");
    assertThat(conversation.history(sessionId))
        .extracting(ChatMessage::content)
        .noneMatch(text -> text.contains("Let me think"));
  }

  @Test
  void execute_WithPreviousHistory_SendsHistoryPlusNewMessage() {
    // Arrange
    conversation.append(sessionId, new ChatMessage(Role.USER, "first"));
    conversation.append(sessionId, new ChatMessage(Role.ASSISTANT, "reply"));
    chatModel.respondWith(new ChatChunk.Content("ok"));

    // Act
    service.execute(command("second", false));

    // Assert
    ChatRequest request = chatModel.requests().getFirst();
    assertThat(request.model()).isEqualTo(MODEL);
    assertThat(request.thinkingEnabled()).isFalse();
    assertThat(request.messages()).extracting(ChatMessage::content)
        .containsExactly("first", "reply", "second");
  }

  @Test
  void execute_WhenCancelled_StoresPartialAnswerWithMarker() {
    // Arrange
    chatModel.respondWith(new ChatChunk.Content("partial")).endWith(TurnStatus.CANCELLED);

    // Act
    TurnResult result = service.execute(command("long question", true));

    // Assert
    assertThat(result.status()).isEqualTo(TurnStatus.CANCELLED);
    assertThat(conversation.history(sessionId).getLast().content())
        .isEqualTo("partial\n[cancelled]");
  }

  @Test
  void execute_WhenInterrupted_StoresPartialAnswerWithMarker() {
    // Arrange
    chatModel.respondWith(new ChatChunk.Content("half")).endWith(TurnStatus.INTERRUPTED);

    // Act
    service.execute(command("question", true));

    // Assert
    assertThat(conversation.history(sessionId).getLast().content())
        .isEqualTo("half\n[interrupted]");
  }

  @Test
  void execute_WhenModelFails_LeavesHistoryUnchanged() {
    // Arrange
    chatModel.failWith(new LlmUnavailableException(ProviderId.OLLAMA, ProviderKind.OLLAMA, "http://localhost:11434",
        new IllegalStateException("refused")));

    // Act & Assert
    assertThatThrownBy(() -> service.execute(command("Hi", true)))
        .isInstanceOf(LlmUnavailableException.class);
    assertThat(conversation.history(sessionId)).isEmpty();
    assertThat(output.results()).isEmpty();
  }

  @Test
  void execute_WithUsage_ReturnsTokenCountersAndCompletesOutput() {
    // Arrange
    chatModel.respondWith(new ChatChunk.Content("done")).reportUsage(new TokenUsage(100, 20));

    // Act
    TurnResult result = service.execute(command("count", true));

    // Assert
    assertThat(result.content()).isEqualTo("done");
    assertThat(result.promptTokens()).isEqualTo(100);
    assertThat(result.completionTokens()).isEqualTo(20);
    assertThat(result.status()).isEqualTo(TurnStatus.COMPLETED);
    assertThat(output.results()).isEqualTo(List.of(result));
  }

  @Test
  void execute_WithAnthropicSession_SendsRequestToAnthropic() {
    // Arrange
    chatModel.respondWith(new ChatChunk.Content("ok"));
    SendMessageCommand command = new SendMessageCommand(
        sessionId, CWD, ProviderId.ANTHROPIC, "claude-opus-5-5", "Hi", true, true, true, false,
        "", false);

    // Act
    service.execute(command);

    // Assert
    assertThat(chatModel.requests()).extracting(ChatRequest::provider, ChatRequest::model)
        .containsExactly(tuple(ProviderId.ANTHROPIC, "claude-opus-5-5"));
    assertThat(catalog.find(sessionId)).map(SessionInfo::provider)
        .contains(ProviderId.ANTHROPIC);
  }

  @Test
  void execute_OnFirstTurn_RegistersSessionWithSingleLineTitle() {
    // Arrange
    chatModel.respondWith(new ChatChunk.Content("ok"));

    // Act
    service.execute(command(
        "  Explain\n  the build  \n\n<file path=\"a.md\">\n# A\n</file>", true));

    // Assert
    assertThat(catalog.find(sessionId)).contains(
        new SessionInfo(sessionId, CWD, ProviderId.OLLAMA, MODEL, "Explain the build", NOW, 0));
  }

  @Test
  void execute_OnLaterTurn_KeepsOriginalMetadata() {
    // Arrange
    chatModel.respondWith(new ChatChunk.Content("ok"));
    service.execute(command("first question", true));

    // Act
    service.execute(command("second question", true));

    // Assert
    assertThat(catalog.find(sessionId)).hasValueSatisfying(
        info -> assertThat(info.title()).isEqualTo("first question"));
  }

  @Test
  void execute_WithThinking_RecordsItSeparatelyFromHistory() {
    // Arrange
    chatModel.respondWith(new ChatChunk.Thinking("step 1, "), new ChatChunk.Thinking("step 2"),
        new ChatChunk.Content("done"));

    // Act
    service.execute(command("go", true));

    // Assert
    assertThat(conversation.thinking(sessionId)).containsExactly("step 1, step 2");
  }

  @Test
  void execute_WhenHistoryReachesThreshold_CompactsAndNotifies() {
    // Arrange
    budget.setContextLength(40);
    chatModel.respondWith(new ChatChunk.Content("a".repeat(60)));
    service.execute(command("q1", false));

    // Act
    service.execute(command("q2", false));

    // Assert
    assertThat(output.compactions()).isNotEmpty();
    assertThat(output.compactions().getLast().compacted()).isTrue();
    assertThat(conversation.history(sessionId).getFirst().role()).isEqualTo(Role.SYSTEM);
  }

  @Test
  void execute_BelowThreshold_DoesNotCompact() {
    // Arrange
    chatModel.respondWith(new ChatChunk.Content("short"));

    // Act
    service.execute(command("q", false));

    // Assert
    assertThat(output.compactions()).isEmpty();
    assertThat(conversation.history(sessionId)).hasSize(2);
  }

  @Test
  void execute_WithProjectRules_SendsThemAsSystemMessageWithoutStoringThem() {
    // Arrange
    instructions.withProject(CWD, "Отвечай кратко.");
    chatModel.respondWith(new ChatChunk.Content("Ок"));

    // Act
    service.execute(command("Hi", false));

    // Assert
    List<ChatMessage> sent = chatModel.requests().getFirst().messages();
    assertThat(sent).extracting(ChatMessage::role).containsExactly(Role.SYSTEM, Role.USER);
    assertThat(sent.getFirst().content()).contains("Отвечай кратко.");
    assertThat(conversation.history(sessionId)).extracting(ChatMessage::role)
        .containsExactly(Role.USER, Role.ASSISTANT);
  }

  @Test
  void execute_FirstTurn_StoresMemorySwitchOnce() {
    // Arrange
    chatModel.respondWith(new ChatChunk.Content("Ок"));
    service.execute(new SendMessageCommand(
        sessionId, CWD, ProviderId.OLLAMA, MODEL, "Hi", false, false, true, false, "", false));
    chatModel.respondWith(new ChatChunk.Content("Ок"));

    // Act
    service.execute(command("Again", false));

    // Assert
    assertThat(settings.memoryEnabled(sessionId)).contains(false);
    assertThat(settings.writes()).isEqualTo(1);
  }

  @Test
  void execute_MemoryOnAndOff_SendsMemoryOnlyWhenOn() {
    // Arrange
    Instant at = Instant.parse("2026-12-18T09:00:00Z");
    memory.save(new MemoryEntry(MemoryId.newId(), MemoryScope.GLOBAL, null,
        "Пользователь пишет на Java", at, at, null));
    chatModel.respondWith(new ChatChunk.Content("Ок"));
    service.execute(command("Hi", false));
    chatModel.respondWith(new ChatChunk.Content("Ок"));

    // Act
    service.execute(new SendMessageCommand(
        sessionId, CWD, ProviderId.OLLAMA, MODEL, "Again", false, false, true, false, "", false));

    // Assert
    assertThat(chatModel.requests().getFirst().messages().getFirst().content())
        .startsWith("# Memory").contains("Пользователь пишет на Java");
    assertThat(chatModel.requests().get(1).messages()).extracting(ChatMessage::role)
        .doesNotContain(Role.SYSTEM);
  }

  private SendMessageCommand command(String text, boolean thinking) {
    return new SendMessageCommand(
        sessionId, CWD, ProviderId.OLLAMA, MODEL, text, thinking, true, true, false, "", false);
  }

  @Test
  void execute_MemoryOnAndToolsSupported_RunsLoopWithMemoryToolsOnly() {
    // Arrange
    chatModel.thenCall(new ToolCall("c1", SaveModelMemoryUseCase.TOOL_NAME,
            "{\"text\":\"Пишет на Kotlin\"}"))
        .thenAnswer(new ChatChunk.Content("Запомнил"));

    // Act
    TurnResult result = service.execute(toolCommand("Я пишу на Kotlin, запомни", true));

    // Assert
    assertThat(result.content()).isEqualTo("Запомнил");
    assertThat(tools.executed()).extracting(ToolCall::name).containsExactly("memory_save");
    ChatRequest first = chatModel.requests().getFirst();
    assertThat(first.tools()).extracting(ToolSpec::name)
        .containsExactly("memory_save", "memory_forget");
    assertThat(first.messages().getFirst().content())
        .doesNotContain("You are a coding assistant")
        .contains("call memory_save before you answer");
    assertThat(conversation.history(sessionId)).extracting(ChatMessage::role).containsExactly(
        Role.USER, Role.ASSISTANT, Role.TOOL_RESULT, Role.ASSISTANT);
  }

  @Test
  void execute_MemoryOffAndToolsSupported_StreamsWithoutTools() {
    // Arrange
    chatModel.respondWith(new ChatChunk.Content("Ок"));

    // Act
    service.execute(toolCommand("Hi", false));

    // Assert
    assertThat(chatModel.requests().getFirst().tools()).isEmpty();
    assertThat(tools.executed()).isEmpty();
  }

  @Test
  void execute_SkillsAndToolsSupportedMemoryOff_RunsLoopWithSkillToolOnly() {
    // Arrange
    skills.global("review", "Review a change", "Шаги ревью");
    chatModel.thenCall(new ToolCall("c1", LoadSkillQuery.TOOL_NAME, "{\"name\":\"review\"}"))
        .thenAnswer(new ChatChunk.Content("Готово"));

    // Act
    TurnResult result = service.execute(toolCommand("Посмотри изменение", false));

    // Assert
    assertThat(result.content()).isEqualTo("Готово");
    ChatRequest first = chatModel.requests().getFirst();
    assertThat(first.tools()).extracting(ToolSpec::name).containsExactly("skill");
    assertThat(first.messages().getFirst().content())
        .startsWith("# Skills")
        .contains("- review: Review a change")
        .doesNotContain("# Memory");
  }

  @Test
  void execute_SkillsWithoutToolSupport_StreamsWithoutSkillsList() {
    // Arrange
    skills.global("review", "Review a change", "Шаги ревью");
    chatModel.respondWith(new ChatChunk.Content("Ок"));

    // Act
    service.execute(new SendMessageCommand(
        sessionId, CWD, ProviderId.OLLAMA, MODEL, "Hi", false, false, true, false, "", false));

    // Assert
    ChatRequest request = chatModel.requests().getFirst();
    assertThat(request.tools()).isEmpty();
    assertThat(request.messages()).extracting(ChatMessage::content)
        .noneMatch(content -> content.contains("# Skills"));
  }

  @Test
  void execute_KnowledgeAndToolsSupported_OffersSearchAndNamesTheCollections() {
    // Arrange
    knowledge.global("docs", true);
    chatModel.thenAnswer(new ChatChunk.Content("Готово"));

    // Act
    service.execute(toolCommand("Что в документах?", false));

    // Assert
    ChatRequest request = chatModel.requests().getFirst();
    assertThat(request.tools()).extracting(ToolSpec::name).containsExactly("knowledge_search");
    assertThat(request.messages().getFirst().content())
        .startsWith("# Knowledge").endsWith("Collections: docs");
    assertThat(settings.knowledgeEnabled(sessionId)).contains(true);
  }

  @Test
  void execute_KnowledgeWithoutToolSupport_PutsFragmentsIntoThePromptOnly() {
    // Arrange
    hits.add(new KnowledgeHitResult("docs", "/docs/a.md", 1, 3, null, 0.9, "Ответ"));
    chatModel.respondWith(new ChatChunk.Content("Ок"));

    // Act
    service.execute(command("Что в документах?", false));

    // Assert
    ChatRequest request = chatModel.requests().getFirst();
    assertThat(request.tools()).isEmpty();
    assertThat(request.messages().getFirst().content())
        .contains("## docs: /docs/a.md, lines 1-3\nОтвет");
    assertThat(conversation.history(sessionId)).extracting(ChatMessage::content)
        .containsExactly("Что в документах?", "Ок");
  }

  @Test
  void execute_KnowledgeSwitchedOff_NeitherOffersNorSearches() {
    // Arrange
    knowledge.global("docs", true);
    hits.add(new KnowledgeHitResult("docs", "/docs/a.md", 1, 3, null, 0.9, "Ответ"));
    chatModel.respondWith(new ChatChunk.Content("Ок")).respondWith(new ChatChunk.Content("Ок"));

    // Act
    service.execute(new SendMessageCommand(
        sessionId, CWD, ProviderId.OLLAMA, MODEL, "Hi", false, false, false, true, "", false));
    service.execute(new SendMessageCommand(
        sessionId, CWD, ProviderId.OLLAMA, MODEL, "Hi", false, false, false, false, "", false));

    // Assert
    assertThat(chatModel.requests()).allSatisfy(request -> {
      assertThat(request.tools()).isEmpty();
      assertThat(request.messages()).extracting(ChatMessage::content)
          .noneMatch(content -> content.contains("# Knowledge"));
    });
    assertThat(settings.knowledgeEnabled(sessionId)).contains(false);
  }

  private SendMessageCommand toolCommand(String text, boolean memoryEnabled) {
    return new SendMessageCommand(
        sessionId, CWD, ProviderId.OLLAMA, MODEL, text, false, memoryEnabled, true, true,
        "", false);
  }
}
