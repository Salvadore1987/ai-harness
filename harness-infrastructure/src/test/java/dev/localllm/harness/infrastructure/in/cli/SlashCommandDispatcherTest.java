package dev.localllm.harness.infrastructure.in.cli;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import dev.localllm.harness.application.dto.result.SessionSummaryResult;
import dev.localllm.harness.application.exception.LlmUnavailableException;
import dev.localllm.harness.application.fixture.FakeInstructionsPort;
import dev.localllm.harness.application.fixture.FakeModelCatalogPort;
import dev.localllm.harness.application.fixture.FakeProviderCatalogPort;
import dev.localllm.harness.application.model.CompactionOutcome;
import dev.localllm.harness.application.model.EngineUsage;
import dev.localllm.harness.application.model.ChatChunk;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.ChatRequest;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.MemoryEntry;
import dev.localllm.harness.application.model.MemoryId;
import dev.localllm.harness.application.model.MemoryScope;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.SessionInfo;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.TranscriptEntry;
import dev.localllm.harness.infrastructure.in.shared.SessionMode;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

import static org.assertj.core.api.Assertions.assertThat;

class SlashCommandDispatcherTest {

  private final CliTestContext context = new CliTestContext();
  private final SlashCommandDispatcher dispatcher = context.dispatcher();
  private final SessionState session = context.session();

  @Test
  void dispatch_Exit_ReturnsExit() {
    // Act
    SlashOutcome outcome = dispatcher.dispatch("/exit", session);

    // Assert
    assertThat(outcome).isEqualTo(SlashOutcome.EXIT);
  }

  @Test
  void dispatch_Help_PrintsCommandListAndContinues() {
    // Act
    SlashOutcome outcome = dispatcher.dispatch("/help", session);

    // Assert
    assertThat(outcome).isEqualTo(SlashOutcome.CONTINUE);
    assertThat(context.terminal.plainText()).contains("/model", "/think", "Ctrl+C");
  }

  @Test
  void dispatch_SaveWithFile_WritesLatestAnswerAsStored() {
    // Arrange
    context.conversation.append(session.getSessionId(), new ChatMessage(Role.USER, "Вопрос"));
    context.conversation.append(session.getSessionId(),
        new ChatMessage(Role.ASSISTANT, "**Ответ** как есть\n"));

    // Act
    SlashOutcome outcome = dispatcher.dispatch("/save notes/answer.md", session);

    // Assert
    assertThat(outcome).isEqualTo(SlashOutcome.CONTINUE);
    assertThat(context.answerFiles.files())
        .containsEntry(CliTestContext.CWD.resolve("notes/answer.md"), "**Ответ** как есть\n");
    assertThat(context.terminal.plainText())
        .contains("Ответ сохранён в /work/project/notes/answer.md (19 симв.)");
  }

  @Test
  void dispatch_SaveWithoutAnswers_ReportsAndContinues() {
    // Act
    SlashOutcome outcome = dispatcher.dispatch("/save", session);

    // Assert
    assertThat(outcome).isEqualTo(SlashOutcome.CONTINUE);
    assertThat(context.answerFiles.files()).isEmpty();
    assertThat(context.terminal.plainText()).contains("✗ Сохранять нечего");
  }

  @Test
  void dispatch_ExportWithFile_WritesWholeSessionAsMarkdown() {
    // Arrange
    registerCurrent();
    context.conversation.append(session.getSessionId(), new ChatMessage(Role.USER, "Вопрос"));
    context.conversation.append(session.getSessionId(), new ChatMessage(Role.ASSISTANT, "Ответ"));

    // Act
    SlashOutcome outcome = dispatcher.dispatch("/export notes/chat.md", session);

    // Assert
    assertThat(outcome).isEqualTo(SlashOutcome.CONTINUE);
    assertThat(context.answerFiles.files().get(CliTestContext.CWD.resolve("notes/chat.md")))
        .startsWith("# Вопрос\n")
        .contains("## Пользователь\n\nВопрос\n\n## Ассистент\n\nОтвет\n");
    assertThat(context.terminal.plainText())
        .contains("Сессия экспортирована в /work/project/notes/chat.md");
  }

  @Test
  void dispatch_ExportWithoutFile_NamesFileBySessionTime() {
    // Arrange
    registerCurrent();
    context.conversation.append(session.getSessionId(), new ChatMessage(Role.USER, "Вопрос"));

    // Act
    dispatcher.dispatch("/export --thinking --no-tools", session);

    // Assert
    assertThat(context.answerFiles.files()).hasSize(1);
    assertThat(context.answerFiles.files().keySet().iterator().next().getFileName().toString())
        .startsWith("session-").endsWith(".md");
  }

  @Test
  void dispatch_ExportWithAgents_WritesTheirWork() {
    // Arrange
    registerCurrent();
    context.conversation.append(session.getSessionId(), ChatMessage.assistant("",
        List.of(new ToolCall("a1", "agent_run", "{\"agent\":\"reviewer\"}"))));
    context.subAgentRecords.add(session.getSessionId(), "a1",
        new TranscriptEntry.Message(new ChatMessage(Role.ASSISTANT, "Работа ревьюера")));

    // Act
    dispatcher.dispatch("/export out.md --agents", session);

    // Assert
    assertThat(context.answerFiles.files().values()).singleElement().asString()
        .contains("Работа ревьюера");
  }

  @Test
  void dispatch_ExportWithUnknownFlag_PrintsUsageWithoutWriting() {
    // Act
    dispatcher.dispatch("/export --pdf", session);

    // Assert
    assertThat(context.answerFiles.files()).isEmpty();
    assertThat(context.terminal.plainText()).contains(
        "Неизвестный флаг --pdf. Формат: /export [файл] [--thinking] [--no-tools] [--memory]"
            + " [--agents]");
  }

  @Test
  void dispatch_ExportNewSession_ReportsNothingToExport() {
    // Act
    SlashOutcome outcome = dispatcher.dispatch("/export", session);

    // Assert
    assertThat(outcome).isEqualTo(SlashOutcome.CONTINUE);
    assertThat(context.answerFiles.files()).isEmpty();
    assertThat(context.terminal.plainText()).contains("✗ Экспортировать нечего");
  }

  @Test
  void dispatch_InitStatusWithRules_ListsFilesWithSizes() {
    // Arrange
    context.instructions.withGlobal("Отвечай кратко.")
        .withProject(CliTestContext.CWD, "Тесты: ./gradlew test");

    // Act
    dispatcher.dispatch("/init status", session);

    // Assert
    assertThat(context.terminal.plainText())
        .contains("Правила INIT.md в каждом ходе:")
        .contains("общие    /harness/INIT.md  15 симв.")
        .contains("проекта  /work/project/INIT.md  21 симв.");
  }

  @Test
  void dispatch_InitStatusWithoutRules_SaysWhereToCreateThem() {
    // Act
    dispatcher.dispatch("/init status", session);

    // Assert
    assertThat(context.terminal.plainText()).contains("Правил нет: создайте ~/.harness/INIT.md");
  }

  @Test
  void dispatch_InitWithUnknownArgument_PrintsUsage() {
    // Act
    dispatcher.dispatch("/init all", session);

    // Assert
    assertThat(context.terminal.plainText()).contains("Формат: /init [status | --global]");
    assertThat(context.chatModel.requests()).isEmpty();
  }

  @Test
  void dispatch_Init_RunsAgentTurnThatWritesRules() {
    // Arrange
    context.chatModel.respondWith(new ChatChunk.Content("Записал INIT.md"));

    // Act
    dispatcher.dispatch("/init", session);

    // Assert
    ChatRequest request = context.chatModel.requests().getFirst();
    assertThat(request.tools()).isNotEmpty();
    assertThat(request.messages().getLast().content())
        .startsWith("/init — study this project and write its rules file /work/project/INIT.md");
    assertThat(session.getMode()).isEqualTo(SessionMode.MANUAL);
    assertThat(context.output.content()).containsExactly("Записал INIT.md");
    assertThat(context.terminal.plainText()).contains("Правила проекта: /work/project/INIT.md");
  }

  @Test
  void dispatch_InitWithModelWithoutTools_CreatesTemplate() {
    // Arrange
    dispatcher.dispatch("/model codellama:7b-instruct", session);

    // Act
    dispatcher.dispatch("/init", session);

    // Assert
    assertThat(context.chatModel.requests()).isEmpty();
    assertThat(context.instructions.written().get(CliTestContext.CWD.resolve("INIT.md")))
        .startsWith("# Проект");
    assertThat(context.terminal.plainText())
        .contains("создан шаблон /work/project/INIT.md");
  }

  @Test
  void dispatch_InitInChat_ExplainsThatRulesNeedAProject() {
    // Arrange
    SessionState chat = new SessionState(FakeModelCatalogPort.QWEN.name(), true,
        FakeInstructionsPort.CHATS);
    chat.startNew(SessionId.newId());

    // Act
    dispatcher.dispatch("/init", chat);

    // Assert
    assertThat(context.chatModel.requests()).isEmpty();
    assertThat(context.terminal.plainText()).contains("/init работает в папке проекта");
  }

  @Test
  void dispatch_InitGlobal_PrintsGlobalFileWithSize() {
    // Arrange
    context.instructions.withGlobal("Отвечай кратко.");

    // Act
    dispatcher.dispatch("/init --global", session);

    // Assert
    assertThat(context.terminal.plainText())
        .containsPattern("Общие правила для всех сессий и чатов: /\\S+/build/harness-home/INIT.md")
        .contains("15 симв.");
  }

  @Test
  void dispatch_RememberAndMemory_SavesGlobalFactAndListsIt() {
    // Act
    dispatcher.dispatch("/remember Отвечай по-русски", session);
    dispatcher.dispatch("/memory", session);

    // Assert
    MemoryEntry entry = context.memory.findAll().getFirst();
    assertThat(entry.scope()).isEqualTo(MemoryScope.GLOBAL);
    assertThat(context.terminal.plainText())
        .contains("Запомнено (общая): " + entry.id().shortId() + "  Отвечай по-русски")
        .contains("  " + entry.id().shortId() + "  общая    Отвечай по-русски");
  }

  @Test
  void dispatch_RememberProject_SavesFactOfThisProject() {
    // Act
    dispatcher.dispatch("/remember --project Тесты: ./gradlew test", session);

    // Assert
    assertThat(context.memory.findAll()).singleElement().satisfies(entry -> {
      assertThat(entry.scope()).isEqualTo(MemoryScope.PROJECT);
      assertThat(entry.project()).isEqualTo(CliTestContext.CWD);
      assertThat(entry.text()).isEqualTo("Тесты: ./gradlew test");
    });
  }

  @Test
  void dispatch_RememberProjectInChat_ExplainsAndSavesNothing() {
    // Arrange
    SessionState chat = new SessionState(FakeModelCatalogPort.QWEN.name(), true,
        FakeInstructionsPort.CHATS);
    chat.startNew(SessionId.newId());

    // Act
    dispatcher.dispatch("/remember --project факт", chat);

    // Assert
    assertThat(context.memory.findAll()).isEmpty();
    assertThat(context.terminal.plainText()).contains("В чате нет проекта");
  }

  @Test
  void dispatch_RememberWithoutText_PrintsUsage() {
    // Act
    dispatcher.dispatch("/remember --project", session);

    // Assert
    assertThat(context.memory.findAll()).isEmpty();
    assertThat(context.terminal.plainText()).contains("Формат: /remember [--project] <текст>");
  }

  @Test
  void dispatch_ForgetByShortId_RemovesEntry() {
    // Arrange
    dispatcher.dispatch("/remember факт", session);
    String shortId = context.memory.findAll().getFirst().id().shortId();

    // Act
    dispatcher.dispatch("/forget " + shortId, session);

    // Assert
    assertThat(context.memory.findAll()).isEmpty();
    assertThat(context.terminal.plainText()).contains("Забыто: " + shortId + "  факт");
  }

  @Test
  void dispatch_ForgetUnknownId_ReportsIt() {
    // Act
    dispatcher.dispatch("/forget 12345678", session);

    // Assert
    assertThat(context.terminal.plainText()).contains("Такой записи в памяти нет");
  }

  @Test
  void dispatch_Memory_ShowsTheEntriesOfEveryAgentInItsGroup() {
    // Arrange
    Instant now = Instant.parse("2026-12-24T10:00:00Z");
    context.memory.save(new MemoryEntry(
        MemoryId.newId(), MemoryScope.GLOBAL, null, "факт агента", now, now, "lead"));

    // Act
    dispatcher.dispatch("/memory", session);

    // Assert
    assertThat(context.terminal.plainText()).contains("Память пуста")
        .containsSubsequence("Память агента lead, видит только он:", "факт агента", "/forget <id>");
  }

  @Test
  void dispatch_MemoryWhenEmpty_SaysHowToRemember() {
    // Act
    dispatcher.dispatch("/memory", session);

    // Assert
    assertThat(context.terminal.plainText()).contains("Память пуста");
  }

  @Test
  void dispatch_MemoryOff_SwitchesSessionAndStoresSwitchOfStoredSession() {
    // Arrange
    registerCurrent();

    // Act
    dispatcher.dispatch("/memory off", session);

    // Assert
    assertThat(session.isMemoryEnabled()).isFalse();
    assertThat(context.sessionSettings.memoryEnabled(session.getSessionId())).contains(false);
    assertThat(context.terminal.plainText()).contains("Память выключена для этой сессии");
  }

  @Test
  void dispatch_MemoryOnInNewSession_SwitchesWithoutStoring() {
    // Arrange
    session.setMemoryEnabled(false);

    // Act
    dispatcher.dispatch("/memory on", session);

    // Assert
    assertThat(session.isMemoryEnabled()).isTrue();
    assertThat(context.sessionSettings.writes()).isZero();
    assertThat(context.terminal.plainText()).contains("Память включена для этой сессии");
  }

  @Test
  void dispatch_MemoryWhenOff_SaysItIsOff() {
    // Arrange
    session.setMemoryEnabled(false);

    // Act
    dispatcher.dispatch("/memory", session);

    // Assert
    assertThat(context.terminal.plainText())
        .contains("Память выключена для этой сессии (/memory on — включить)");
  }

  @Test
  void dispatch_ExportWithMemory_AddsMemorySection() {
    // Arrange
    registerCurrent();
    context.conversation.append(session.getSessionId(), new ChatMessage(Role.USER, "Вопрос"));
    dispatcher.dispatch("/remember Отвечай по-русски", session);

    // Act
    dispatcher.dispatch("/export chat.md --memory", session);

    // Assert
    assertThat(context.answerFiles.files().get(CliTestContext.CWD.resolve("chat.md")))
        .contains("## Память\n\n- Отвечай по-русски _(общая, ");
  }

  @Test
  void dispatch_ResumeSessionWithMemoryOff_RestoresSwitch() {
    // Arrange
    SessionInfo stored = register("Earlier work");
    context.sessionSettings.saveMemoryEnabled(stored.sessionId(), false);

    // Act
    dispatcher.dispatch("/resume " + stored.sessionId(), session);

    // Assert
    assertThat(session.getSessionId()).isEqualTo(stored.sessionId());
    assertThat(session.isMemoryEnabled()).isFalse();
  }

  @Test
  void dispatch_MemoryExport_WritesMarkdownIntoProject() {
    // Arrange
    dispatcher.dispatch("/remember Отвечай по-русски", session);

    // Act
    dispatcher.dispatch("/memory export notes/memory.md", session);

    // Assert
    assertThat(context.answerFiles.files().get(CliTestContext.CWD.resolve("notes/memory.md")))
        .startsWith("# Память").contains("- Отвечай по-русски");
    assertThat(context.terminal.plainText())
        .contains("Память экспортирована в /work/project/notes/memory.md");
  }

  @Test
  void dispatch_ContextWithRules_ShowsTokensBySection() {
    // Arrange
    context.instructions.withProject(CliTestContext.CWD, "r".repeat(400));

    // Act
    dispatcher.dispatch("/context", session);

    // Assert
    assertThat(context.terminal.plainText())
        .containsPattern("Контекст: ~\\d+ из 65536 токенов")
        .contains("правила INIT.md ~")
        .contains("история ~");
  }

  @Test
  void dispatch_ModelWithoutArgument_ListsModelsMarkingTheCurrentOne() {
    // Act
    dispatcher.dispatch("/model", session);

    // Assert
    assertThat(context.terminal.plainText())
        .contains("* qwen3.5:27b")
        .contains("  codellama:7b-instruct")
        .contains("thinking tools");
  }

  @Test
  void dispatch_List_PrintsHeaderAndInstalledModelsMarkingTheCurrentOne() {
    // Act
    SlashOutcome outcome = dispatcher.dispatch("/list", session);

    // Assert
    assertThat(outcome).isEqualTo(SlashOutcome.CONTINUE);
    assertThat(context.terminal.plainText())
        .contains("МОДЕЛЬ", "ВОЗМОЖНОСТИ")
        .contains("* qwen3.5:27b")
        .contains("  codellama:7b-instruct");
  }

  @ParameterizedTest
  @ValueSource(strings = {"/list", "/model", "/ps"})
  void dispatch_ModelLists_PrintPidOfLoadedModel(String command) {
    // Act
    dispatcher.dispatch(command, session);

    // Assert
    assertThat(context.terminal.plainText().lines())
        .anyMatch(line -> line.contains("МОДЕЛЬ") && line.contains("PID"))
        .anyMatch(line -> line.contains("qwen3.5:27b") && line.contains(" 63490 "))
        .noneMatch(line -> line.contains("codellama") && line.contains("63490"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"/stop qwen3.5:27b", "/stop 63490"})
  void dispatch_StopByNameOrPid_UnloadsTheModelAndKeepsTheSession(String command) {
    // Act
    SlashOutcome outcome = dispatcher.dispatch(command, session);

    // Assert
    assertThat(outcome).isEqualTo(SlashOutcome.CONTINUE);
    assertThat(context.runningModels.listRunning()).isEmpty();
    assertThat(session.getModel()).isEqualTo("qwen3.5:27b");
    assertThat(context.terminal.plainText())
        .contains("Модель остановлена: qwen3.5:27b (PID 63490)", "загрузит её снова");
  }

  @Test
  void dispatch_StopUnknownTarget_ReportsAndStopsNothing() {
    // Act
    dispatcher.dispatch("/stop 1", session);

    // Assert
    assertThat(context.runningModels.listRunning()).hasSize(1);
    assertThat(context.terminal.plainText())
        .contains("✗ Нет загруженной модели с именем или PID 1");
  }

  @Test
  void dispatch_StopWithoutArgument_PrintsUsage() {
    // Act
    dispatcher.dispatch("/stop", session);

    // Assert
    assertThat(context.runningModels.listRunning()).hasSize(1);
    assertThat(context.terminal.plainText()).contains("Использование: /stop <имя|PID>");
  }

  @Test
  void dispatch_StopWithAnthropic_ExplainsItIsNotSupported() {
    // Arrange
    CliTestContext anthropicContext = new CliTestContext(
        FakeProviderCatalogPort.OLLAMA, FakeProviderCatalogPort.ANTHROPIC);
    SessionState current = anthropicContext.session();
    SlashCommandDispatcher anthropicDispatcher = anthropicContext.dispatcher();
    anthropicDispatcher.dispatch("/provider anthropic", current);

    // Act
    anthropicDispatcher.dispatch("/stop qwen3.5:27b", current);

    // Assert
    assertThat(anthropicContext.runningModels.listRunning()).hasSize(1);
    assertThat(anthropicContext.terminal.plainText())
        .contains("/stop не поддерживается провайдером anthropic");
  }

  @Test
  void dispatch_ListWithPrefix_PrintsOnlyMatchingModels() {
    // Act
    dispatcher.dispatch("/list codellama", session);

    // Assert
    assertThat(context.terminal.plainText())
        .contains("codellama:7b-instruct")
        .doesNotContain("qwen3.5:27b");
  }

  @Test
  void dispatch_Ps_PrintsLoadedModelWithSizeProcessorContextAndUnloadTime() {
    // Act
    SlashOutcome outcome = dispatcher.dispatch("/ps", session);

    // Assert
    assertThat(outcome).isEqualTo(SlashOutcome.CONTINUE);
    assertThat(context.terminal.plainText())
        .contains("МОДЕЛЬ", "ПРОЦЕССОР", "ВЫГРУЗКА")
        .contains("qwen3.5:27b", "20 GB", "100% GPU", "32768", "через 2 мин");
  }

  @Test
  void dispatch_PsWhenOllamaDown_ReportsAndContinues() {
    // Arrange
    context.runningModels.failWith(
        new LlmUnavailableException(ProviderId.OLLAMA, ProviderKind.OLLAMA, "http://localhost:11434", new IllegalStateException()));

    // Act
    SlashOutcome outcome = dispatcher.dispatch("/ps", session);

    // Assert
    assertThat(outcome).isEqualTo(SlashOutcome.CONTINUE);
    assertThat(context.terminal.plainText()).contains("Ollama недоступна");
  }

  @Test
  void dispatch_ModelSwitchToModelWithoutThinking_TurnsThinkingOff() {
    // Act
    dispatcher.dispatch("/model codellama:7b-instruct", session);

    // Assert
    assertThat(session.getModel()).isEqualTo("codellama:7b-instruct");
    assertThat(session.isThinkingEnabled()).isFalse();
    assertThat(context.terminal.plainText()).contains("режим выключен");
  }

  @Test
  void dispatch_ModelUnknown_ReportsPullHintAndKeepsCurrentModel() {
    // Act
    SlashOutcome outcome = dispatcher.dispatch("/model llama9:1t", session);

    // Assert
    assertThat(outcome).isEqualTo(SlashOutcome.CONTINUE);
    assertThat(session.getModel()).isEqualTo("qwen3.5:27b");
    assertThat(context.terminal.plainText()).contains("✗ Модель llama9:1t не найдена",
        "ollama pull llama9:1t");
  }

  @Test
  void dispatch_ThinkOff_TurnsThinkingOff() {
    // Act
    dispatcher.dispatch("/think off", session);

    // Assert
    assertThat(session.isThinkingEnabled()).isFalse();
    assertThat(context.terminal.plainText()).contains("Режим размышлений: off");
  }

  @Test
  void dispatch_ThinkOnForModelWithoutThinking_ReportsErrorAndStaysOff() {
    // Arrange
    dispatcher.dispatch("/model codellama:7b-instruct", session);

    // Act
    dispatcher.dispatch("/think on", session);

    // Assert
    assertThat(session.isThinkingEnabled()).isFalse();
    assertThat(context.terminal.plainText()).contains("✗ Режим размышлений недоступен");
  }

  @Test
  void dispatch_ThinkWithInvalidArgument_PrintsUsage() {
    // Act
    dispatcher.dispatch("/think maybe", session);

    // Assert
    assertThat(context.terminal.plainText()).contains("Использование: /think on|off");
  }

  @Test
  void dispatch_Clear_StartsNewSession() {
    // Arrange
    SessionId before = session.getSessionId();

    // Act
    dispatcher.dispatch("/clear", session);

    // Assert
    assertThat(session.getSessionId()).isNotNull().isNotEqualTo(before);
    assertThat(context.terminal.plainText()).contains("/resume");
  }

  @Test
  void dispatch_Sessions_ListsStoredSessionsWithShortIds() {
    // Arrange
    SessionInfo stored = register("Explain the build");

    // Act
    dispatcher.dispatch("/sessions", session);

    // Assert
    assertThat(context.terminal.plainText())
        .contains(stored.sessionId().toString().substring(0, 13))
        .contains("Explain the build")
        .contains("/resume <id>");
  }

  @Test
  void dispatch_Purge_DeletesOtherSessionsAndKeepsCurrent() {
    // Arrange
    SessionInfo stored = register("Earlier work");
    SessionInfo current = register("Current work");
    session.resume(new SessionSummaryResult(current.sessionId(), current.title(),
        current.provider(), current.model(), current.createdAt(), current.messageCount(),
        null, null, null));

    // Act
    dispatcher.dispatch("/purge", session);

    // Assert
    assertThat(context.catalog.find(stored.sessionId())).isEmpty();
    assertThat(context.catalog.find(current.sessionId())).isPresent();
    assertThat(context.terminal.plainText()).contains("Удалено сессий: 1");
  }

  @Test
  void dispatch_PurgeWithoutStoredSessions_SaysNothingToDelete() {
    // Act
    dispatcher.dispatch("/purge", session);

    // Assert
    assertThat(context.terminal.plainText()).contains("Удалять нечего");
  }

  @Test
  void dispatch_ResumeWithoutArgument_SwitchesToLatestSession() {
    // Arrange
    SessionInfo stored = register("Earlier work");

    // Act
    dispatcher.dispatch("/resume", session);

    // Assert
    assertThat(session.getSessionId()).isEqualTo(stored.sessionId());
    assertThat(session.getTitle()).isEqualTo("Earlier work");
  }

  @Test
  void dispatch_ResumeSessionOfOtherModel_RestoresItsModelAndCapabilities() {
    // Arrange
    SessionInfo stored = new SessionInfo(SessionId.newId(), CliTestContext.CWD,
        ProviderId.OLLAMA, FakeModelCatalogPort.CODELLAMA.name(), "Old work",
        Instant.parse("2026-10-29T10:00:00Z"), 2);
    context.catalog.register(stored);

    // Act
    dispatcher.dispatch("/resume", session);

    // Assert
    assertThat(session.getSessionId()).isEqualTo(stored.sessionId());
    assertThat(session.getProvider()).isEqualTo(ProviderId.OLLAMA);
    assertThat(session.getModel()).isEqualTo(FakeModelCatalogPort.CODELLAMA.name());
    assertThat(session.isThinkingSupported()).isFalse();
    assertThat(context.terminal.plainText()).contains("Модель: codellama:7b-instruct");
  }

  @Test
  void dispatch_ResumeSessionOfUnavailableProvider_KeepsCurrentSession() {
    // Arrange
    SessionId current = session.getSessionId();
    context.catalog.register(new SessionInfo(SessionId.newId(), CliTestContext.CWD,
        ProviderId.ANTHROPIC, "claude-opus-5-5", "Claude work",
        Instant.parse("2026-10-29T10:00:00Z"), 2));

    // Act
    dispatcher.dispatch("/resume", session);

    // Assert
    assertThat(session.getSessionId()).isEqualTo(current);
    assertThat(session.getProvider()).isEqualTo(ProviderId.OLLAMA);
    assertThat(session.getModel()).isEqualTo(FakeModelCatalogPort.QWEN.name());
    assertThat(context.terminal.plainText())
        .contains("Провайдер anthropic недоступен: задайте ANTHROPIC_API_KEY");
  }

  @Test
  void dispatch_ResumeUnknown_ReportsSessionNotFound() {
    // Act
    dispatcher.dispatch("/resume ffff", session);

    // Assert
    assertThat(context.terminal.plainText()).contains("✗ Сессия не найдена");
  }

  @Test
  void dispatch_Compact_SummarizesLongHistory() {
    // Arrange
    SessionId current = session.getSessionId();
    for (String text : new String[] {"q1", "a1", "q2", "a2", "q3", "a3"}) {
      context.conversation.append(current,
          new ChatMessage(text.startsWith("q") ? Role.USER : Role.ASSISTANT, text));
    }
    context.chatModel.respondWith(new ChatChunk.Content("summary"));
    context.budget.setContextLength(40);

    // Act
    dispatcher.dispatch("/compact", session);

    // Assert
    assertThat(context.conversation.history(current)).hasSize(3);
    assertThat(context.terminal.plainText()).contains("История сжата");
  }

  @ParameterizedTest
  @CsvSource({"plan, PLAN", "manual, MANUAL", "Accept-Edits, ACCEPT_EDITS", "auto, AUTO",
      "agent, AUTO"})
  void dispatch_ModeWithName_SwitchesMode(String name, SessionMode expected) {
    // Act
    dispatcher.dispatch("/mode " + name, session);

    // Assert
    assertThat(session.getMode()).isEqualTo(expected);
    assertThat(context.terminal.plainText()).contains("Режим: " + expected.label());
  }

  @Test
  void dispatch_ModeWithoutArgument_ShowsCurrentMode() {
    // Act
    dispatcher.dispatch("/mode", session);

    // Assert
    assertThat(context.terminal.plainText()).contains("Режим: manual");
  }

  @Test
  void dispatch_ModeWithUnknownValue_PrintsUsage() {
    // Act
    dispatcher.dispatch("/mode turbo", session);

    // Assert
    assertThat(session.getMode()).isEqualTo(SessionMode.MANUAL);
    assertThat(context.terminal.plainText())
        .contains("Использование: /mode plan|manual|accept-edits|auto");
  }

  @Test
  void dispatch_ModeChatInProject_IsRefusedWithHint() {
    // Act
    dispatcher.dispatch("/mode chat", session);

    // Assert
    assertThat(session.getMode()).isEqualTo(SessionMode.MANUAL);
    assertThat(context.terminal.plainText()).contains("выберите режим plan");
  }

  @Test
  void dispatch_ModeChatOutsideProject_SwitchesMode() {
    // Arrange
    session.setProject(false);

    // Act
    dispatcher.dispatch("/mode chat", session);

    // Assert
    assertThat(session.getMode()).isEqualTo(SessionMode.CHAT);
  }

  @Test
  void dispatch_ModelWithToolsAfterChat_ReturnsToManual() {
    // Arrange
    dispatcher.dispatch("/model codellama:7b-instruct", session);

    // Act
    dispatcher.dispatch("/model qwen3.5:27b", session);

    // Assert
    assertThat(session.getMode()).isEqualTo(SessionMode.MANUAL);
    assertThat(context.terminal.plainText()).contains("режим manual");
  }

  @Test
  void dispatch_ResumeInAutoMode_ReturnsToManual() {
    // Arrange
    context.catalog.register(new SessionInfo(SessionId.newId(), CliTestContext.CWD,
        ProviderId.OLLAMA, FakeModelCatalogPort.QWEN.name(), "Old work",
        Instant.parse("2026-10-29T10:00:00Z"), 2));
    dispatcher.dispatch("/mode auto", session);

    // Act
    dispatcher.dispatch("/resume", session);

    // Assert
    assertThat(session.getMode()).isEqualTo(SessionMode.MANUAL);
  }

  @Test
  void dispatch_ModeAgentForModelWithoutTools_KeepsChat() {
    // Arrange
    dispatcher.dispatch("/model codellama:7b-instruct", session);

    // Act
    dispatcher.dispatch("/mode agent", session);

    // Assert
    assertThat(session.getMode()).isEqualTo(SessionMode.CHAT);
    assertThat(context.terminal.plainText()).contains("не поддерживает инструменты");
  }

  @Test
  void dispatch_ModelWithoutToolsInAgentMode_FallsBackToChat() {
    // Arrange
    dispatcher.dispatch("/mode agent", session);

    // Act
    dispatcher.dispatch("/model codellama:7b-instruct", session);

    // Assert
    assertThat(session.getMode()).isEqualTo(SessionMode.CHAT);
    assertThat(context.terminal.plainText()).contains("режим chat");
  }

  @Test
  void dispatch_Tools_ListsToolsWithSource() {
    // Act
    dispatcher.dispatch("/tools", session);

    // Assert
    assertThat(context.terminal.plainText())
        .contains("read_file                builtin  Fake read_file")
        .contains("glob                     builtin  Fake glob")
        .contains("mcp__fs__list_directory  fs       Fake mcp__fs__list_directory");
  }

  @Test
  void dispatch_PsWithClaudeCode_SaysClaudeCodeRunsTheModel() {
    // Arrange
    CliTestContext engineContext = new CliTestContext(
        FakeProviderCatalogPort.OLLAMA, FakeProviderCatalogPort.CLAUDE_CODE);
    SessionState current = engineContext.session();
    SlashCommandDispatcher engineDispatcher = engineContext.dispatcher();
    engineDispatcher.dispatch("/provider claude-code", current);

    // Act
    engineDispatcher.dispatch("/ps", current);

    // Assert
    assertThat(engineContext.terminal.plainText())
        .contains("/ps не поддерживается провайдером claude-code: модель запускает Claude Code")
        .doesNotContain("100% GPU");
  }

  @Test
  void dispatch_CompactWithClaudeCode_AsksTheEngine() {
    // Arrange
    CliTestContext engineContext = new CliTestContext(
        FakeProviderCatalogPort.OLLAMA, FakeProviderCatalogPort.CLAUDE_CODE);
    SessionState current = engineContext.session();
    SlashCommandDispatcher engineDispatcher = engineContext.dispatcher();
    engineDispatcher.dispatch("/provider claude-code", current);
    engineContext.engine().compactWith(new CompactionOutcome(true, true, 52_000, 4_100));

    // Act
    engineDispatcher.dispatch("/compact", current);

    // Assert
    assertThat(engineContext.engine().compactions()).singleElement()
        .satisfies(request -> assertThat(request.text()).isEqualTo("/compact"));
    assertThat(engineContext.terminal.plainText()).contains("История сжата: ~52000 → ~4100");
  }

  @Test
  void dispatch_ContextWithClaudeCodeAfterATurn_PrintsWhatTheEngineReported() {
    // Arrange
    CliTestContext engineContext = new CliTestContext(
        FakeProviderCatalogPort.OLLAMA, FakeProviderCatalogPort.CLAUDE_CODE);
    SessionState current = engineContext.session();
    current.setMemoryEnabled(false);
    SlashCommandDispatcher engineDispatcher = engineContext.dispatcher();
    engineDispatcher.dispatch("/provider claude-code", current);
    engineContext.engine().reportUsage(current.getSessionId(), new EngineUsage(
        FakeProviderCatalogPort.CLAUDE_CODE.provider(), "claude-opus-5-5", 250_000, 1_000_000,
        64_000, 0.4215));

    // Act
    engineDispatcher.dispatch("/context", current);

    // Assert
    assertThat(engineContext.terminal.plainText())
        .contains("Контекст: 250000 из 1000000 токенов (25 %), по данным Claude Code")
        .contains("модель claude-opus-5-5")
        .contains("$0.4215");
  }

  @Test
  void dispatch_ToolsWithUnknownPrefix_SaysNothingMatches() {
    // Act
    dispatcher.dispatch("/tools zzz", session);

    // Assert
    assertThat(context.terminal.plainText()).contains("Нет инструментов на zzz");
  }

  @Test
  void dispatch_Context_PrintsUsage() {
    // Arrange
    session.setMemoryEnabled(false);
    session.setMode(SessionMode.CHAT);

    // Act
    dispatcher.dispatch("/context", session);

    // Assert
    assertThat(context.terminal.plainText()).contains("Контекст: ~0 из 65536 токенов (0 %)");
  }

  @Test
  void dispatch_ContextWithMemoryAndToolModel_CountsMemoryHint() {
    // Act
    dispatcher.dispatch("/context", session);

    // Assert
    assertThat(context.terminal.plainText()).containsPattern("память ~\\d+ · история ~0");
  }

  @Test
  void dispatch_ProviderWithoutArgument_ListsProvidersMarkingActive() {
    // Act
    dispatcher.dispatch("/provider", session);

    // Assert
    assertThat(context.terminal.plainText())
        .containsPattern("\\* ollama +доступен +qwen3\\.5:27b")
        .containsPattern("  anthropic +недоступен +claude-opus-5-5");
  }

  @Test
  void dispatch_Providers_PrintsConfigurationsWithMaskedKeysMarkingActive() {
    // Arrange
    context.definitions.add(ProviderCliFixtures.ollama());
    context.definitions.add(ProviderCliFixtures.work());

    // Act
    dispatcher.dispatch("/providers", session);

    // Assert
    assertThat(context.terminal.plainText())
        .containsPattern("\\* +ollama +ollama +qwen3\\.5:27b +— +окружение +доступен")
        .containsPattern("work-deepseek +openai +deepseek-v4-pro +••••1234 +сохранён +недоступен")
        .contains("harness providers add");
  }

  @Test
  void argumentCompletions_ForProvider_OffersTheProviderIds() {
    // Act
    List<String> ids = dispatcher.argumentCompletions(session, "/provider");
    List<String> none = dispatcher.argumentCompletions(session, "/model");

    // Assert
    assertThat(ids).containsExactly("ollama", "anthropic");
    assertThat(none).isEmpty();
  }

  @Test
  void dispatch_ProviderAnthropic_StartsNewSessionWithItsDefaultModel() {
    // Arrange
    CliTestContext anthropicContext = new CliTestContext(
        FakeProviderCatalogPort.OLLAMA, FakeProviderCatalogPort.ANTHROPIC);
    SessionState current = anthropicContext.session();
    SessionId previous = current.getSessionId();

    // Act
    anthropicContext.dispatcher().dispatch("/provider Anthropic", current);

    // Assert
    assertThat(current.getProvider()).isEqualTo(ProviderId.ANTHROPIC);
    assertThat(current.getModel()).isEqualTo(FakeModelCatalogPort.CLAUDE.name());
    assertThat(current.getSessionId()).isNotNull().isNotEqualTo(previous);
    assertThat(anthropicContext.terminal.plainText())
        .contains("Провайдер: anthropic. Новая сессия", "Модель: claude-opus-5-5");
  }

  @Test
  void dispatch_ProviderUnavailable_KeepsCurrentSessionAndModel() {
    // Arrange
    SessionId current = session.getSessionId();

    // Act
    dispatcher.dispatch("/provider anthropic", session);

    // Assert
    assertThat(session.getProvider()).isEqualTo(ProviderId.OLLAMA);
    assertThat(session.getModel()).isEqualTo(FakeModelCatalogPort.QWEN.name());
    assertThat(session.getSessionId()).isEqualTo(current);
    assertThat(context.terminal.plainText())
        .contains("Провайдер anthropic недоступен: задайте ANTHROPIC_API_KEY");
  }

  @Test
  void dispatch_ProviderAlreadyActive_KeepsCurrentSession() {
    // Arrange
    SessionId current = session.getSessionId();

    // Act
    dispatcher.dispatch("/provider ollama", session);

    // Assert
    assertThat(session.getSessionId()).isEqualTo(current);
    assertThat(context.terminal.plainText()).contains("Провайдер ollama уже активен");
  }

  @Test
  void dispatch_ProviderUnknown_ListsKnownNames() {
    // Act
    dispatcher.dispatch("/provider openai", session);

    // Assert
    assertThat(session.getProvider()).isEqualTo(ProviderId.OLLAMA);
    assertThat(context.terminal.plainText())
        .contains("Неизвестный провайдер openai. Доступны: ollama, anthropic");
  }

  @Test
  void dispatch_PsWithAnthropic_SaysNotSupported() {
    // Arrange
    CliTestContext anthropicContext = new CliTestContext(
        FakeProviderCatalogPort.OLLAMA, FakeProviderCatalogPort.ANTHROPIC);
    SessionState current = anthropicContext.session();
    SlashCommandDispatcher anthropicDispatcher = anthropicContext.dispatcher();
    anthropicDispatcher.dispatch("/provider anthropic", current);

    // Act
    anthropicDispatcher.dispatch("/ps", current);

    // Assert
    assertThat(anthropicContext.terminal.plainText())
        .contains("/ps не поддерживается провайдером anthropic")
        .doesNotContain("100% GPU");
  }

  @Test
  void dispatch_ListWithAnthropic_ShowsOnlyClaudeModels() {
    // Arrange
    CliTestContext anthropicContext = new CliTestContext(
        FakeProviderCatalogPort.OLLAMA, FakeProviderCatalogPort.ANTHROPIC);
    SessionState current = anthropicContext.session();
    SlashCommandDispatcher anthropicDispatcher = anthropicContext.dispatcher();
    anthropicDispatcher.dispatch("/provider anthropic", current);

    // Act
    anthropicDispatcher.dispatch("/list", current);

    // Assert
    assertThat(anthropicContext.terminal.plainText())
        .contains("* claude-opus-5-5")
        .doesNotContain("codellama");
  }

  @Test
  void dispatch_UnknownCommand_PrintsHint() {
    // Act
    dispatcher.dispatch("/frobnicate", session);

    // Assert
    assertThat(context.terminal.plainText()).contains("Неизвестная команда /frobnicate");
  }

  private void registerCurrent() {
    context.catalog.register(new SessionInfo(session.getSessionId(), CliTestContext.CWD,
        ProviderId.OLLAMA, "qwen3.5:27b", "Вопрос", Instant.parse("2026-10-29T10:00:00Z"), 2));
  }

  private SessionInfo register(String title) {
    SessionInfo info = new SessionInfo(SessionId.newId(), CliTestContext.CWD, ProviderId.OLLAMA,
        "qwen3.5:27b", title, Instant.parse("2026-10-29T10:00:00Z"), 4);
    context.catalog.register(info);
    return info;
  }

  @Test
  void dispatch_Agents_ListsTheAgentsOfTheSession() {
    // Arrange
    dispatcher.dispatch("/agents", session);
    context.agents.addBroken("reviewer", "not YAML");

    // Act
    dispatcher.dispatch("/agents", session);

    // Assert
    assertThat(context.terminal.plainText()).contains("Агентов нет", "harness agents add")
        .containsPattern("reviewer +общий +— +файл не читается: not YAML +/harness/agents/");
    assertThat(dispatcher.completions(session)).contains("/agents");
  }

  @Test
  void dispatch_AgentsAuto_SwitchesTheAutostartOfTheSession() {
    // Act
    dispatcher.dispatch("/agents auto on", session);
    boolean on = session.isAgentAutostart();
    dispatcher.dispatch("/agents", session);
    dispatcher.dispatch("/agents auto off", session);
    dispatcher.dispatch("/agents auto", session);

    // Assert
    assertThat(on).isTrue();
    assertThat(session.isAgentAutostart()).isFalse();
    assertThat(context.terminal.plainText()).contains("Автозапуск агентов включён",
        "Автозапуск включён", "Автозапуск агентов выключен",
        "Использование: /agents [auto on|off]");
    assertThat(dispatcher.argumentCompletions(session, "/agents")).containsExactly("auto");
    assertThat(dispatcher.argumentCompletions(session, "/agents auto"))
        .containsExactly("on", "off");
  }

  @Test
  void dispatch_Skills_ListsSkillsWithSource() {
    // Arrange
    context.skills.global("review", "Review a change", "Шаги")
        .project(CliTestContext.CWD, "deploy", "Deploy the service", "Шаги");

    // Act
    dispatcher.dispatch("/skills", session);

    // Assert
    assertThat(context.terminal.plainText())
        .containsPattern("deploy +проект +Deploy the service")
        .containsPattern("review +общий +Review a change")
        .contains("Вызов: /<имя> [аргументы]");
  }

  @Test
  void dispatch_SkillsWithoutAny_ExplainsWhereToPutThem() {
    // Act
    dispatcher.dispatch("/skills", session);

    // Assert
    assertThat(context.terminal.plainText()).contains("Skills нет", "~/.harness/skills/");
  }

  @Test
  void dispatch_SkillName_SendsCallWithInstructions() {
    // Arrange
    context.skills.global("review", "Review a change", "Проверь тесты");
    context.chatModel.respondWith(new ChatChunk.Content("Готово"));

    // Act
    dispatcher.dispatch("/review последний коммит", session);

    // Assert
    ChatRequest request = context.chatModel.requests().getFirst();
    assertThat(request.messages().getLast().content())
        .startsWith("/review последний коммит\n\nFollow the skill \"review\"")
        .endsWith("Проверь тесты");
  }

  @Test
  void dispatch_SkillCommandWithBuiltinName_CallsTheSkill() {
    // Arrange
    context.skills.global("init", "Custom init", "Свои шаги");
    context.chatModel.respondWith(new ChatChunk.Content("Готово"));

    // Act
    dispatcher.dispatch("/skill init", session);

    // Assert
    assertThat(context.chatModel.requests().getFirst().messages().getLast().content())
        .startsWith("/init\n\n").endsWith("Свои шаги");
  }

  @Test
  void dispatch_UnknownSkill_ReportsAndSendsNothing() {
    // Act
    dispatcher.dispatch("/skill deploy", session);
    dispatcher.dispatch("/deploy", session);

    // Assert
    assertThat(context.chatModel.requests()).isEmpty();
    assertThat(context.terminal.plainText())
        .contains("Такого skill нет. Список: /skills")
        .contains("Неизвестная команда /deploy");
  }

  @Test
  void completions_WithSkills_AddsThemAfterCommands() {
    // Arrange
    context.skills.global("review", "Review a change", "Шаги")
        .global("memory", "Clashes with a command", "Шаги");

    // Act
    List<String> completions = dispatcher.completions(session);

    // Assert
    assertThat(completions).endsWith("/review").containsOnlyOnce("/memory");
  }
}
