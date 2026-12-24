package dev.localllm.harness.infrastructure.out.tools;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mapstruct.factory.Mappers;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;

import dev.localllm.harness.adapter.ollama.OllamaChatAdapter;
import dev.localllm.harness.adapter.ollama.config.OllamaProperties.ToolCallModeType;
import dev.localllm.harness.adapter.ollama.fixture.OllamaTestProperties;
import dev.localllm.harness.adapter.ollama.fixture.OllamaTestSupport;
import dev.localllm.harness.application.dto.command.InitProjectCommand;
import dev.localllm.harness.application.dto.command.RunAgentTurnCommand;
import dev.localllm.harness.application.dto.result.InitProjectResult;
import dev.localllm.harness.application.dto.result.TurnResult;
import dev.localllm.harness.application.fixture.FakeAgentEnginePort;
import dev.localllm.harness.application.fixture.FakeApprovalPort;
import dev.localllm.harness.application.fixture.FakeInstructionsPort;
import dev.localllm.harness.application.fixture.FakeModelCatalogPort;
import dev.localllm.harness.application.fixture.FakeProviderCatalogPort;
import dev.localllm.harness.application.fixture.FakeSessionCatalogPort;
import dev.localllm.harness.application.fixture.FixedContextBudgetPort;
import dev.localllm.harness.application.fixture.InMemoryAgentCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryConversationPort;
import dev.localllm.harness.application.fixture.InMemoryKnowledgeCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryMemoryPort;
import dev.localllm.harness.application.fixture.InMemoryPermissionSettingsPort;
import dev.localllm.harness.application.fixture.InMemorySessionSettingsPort;
import dev.localllm.harness.application.fixture.InMemorySkillCatalogPort;
import dev.localllm.harness.application.fixture.InMemorySubAgentRecordPort;
import dev.localllm.harness.application.fixture.RecordingTurnOutputPort;
import dev.localllm.harness.application.mapper.AgentApplicationMapper;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.AgentPolicy;
import dev.localllm.harness.application.model.ApprovalDecision;
import dev.localllm.harness.application.model.ApprovalReason;
import dev.localllm.harness.application.model.ApprovalRequest;
import dev.localllm.harness.application.model.ContextPolicy;
import dev.localllm.harness.application.model.InitOutcome;
import dev.localllm.harness.application.model.PermissionMode;
import dev.localllm.harness.application.model.PromptPolicy;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.TurnStatus;
import dev.localllm.harness.application.port.out.ChatModelPort;
import dev.localllm.harness.application.service.AgentEngineTurn;
import dev.localllm.harness.application.service.AgentLoopService;
import dev.localllm.harness.application.service.AgentParallelLimit;
import dev.localllm.harness.application.service.AgentTurns;
import dev.localllm.harness.application.service.ContextMeter;
import dev.localllm.harness.application.service.ConversationCompactor;
import dev.localllm.harness.application.service.InitProjectService;
import dev.localllm.harness.application.service.LocateProjectRulesQueryService;
import dev.localllm.harness.application.service.RunSubAgentService;
import dev.localllm.harness.application.service.SessionRegistrar;
import dev.localllm.harness.application.service.SystemPromptBuilder;
import dev.localllm.harness.application.service.ToolCallGuard;
import dev.localllm.harness.application.service.ToolLoop;
import dev.localllm.harness.application.service.TurnCancellation;
import dev.localllm.harness.application.service.TurnTools;
import dev.localllm.harness.infrastructure.TestProperties;
import dev.localllm.harness.infrastructure.TestTerminals;
import dev.localllm.harness.infrastructure.config.HarnessProperties;
import dev.localllm.harness.infrastructure.out.instructions.FileInstructionsAdapter;
import dev.localllm.harness.infrastructure.out.mcp.McpConnector;
import dev.localllm.harness.infrastructure.out.mcp.McpStartupReporter;
import dev.localllm.harness.infrastructure.out.mcp.McpTestSupport;
import dev.localllm.harness.infrastructure.out.routing.LlmProviderRegistry;
import dev.localllm.harness.infrastructure.out.routing.RoutingChatModelAdapter;
import dev.localllm.harness.infrastructure.out.tools.mapper.ToolSpecSpringAiMapper;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The agent loop on the local {@code qwen3.5:27b} with the real file tools.
 *
 * <p>Started with {@code ./gradlew test -PincludeTags=live}; prints the turn duration of each
 * scenario: native tool calls with and without thinking, the text-json protocol, an edit and a
 * tool of a stdio MCP server.
 */
@Tag("live")
class AgentLiveIT {

  private static final String BASE_URL = "http://localhost:11434";
  private static final String QUESTION =
      "Прочитай файл Calc.java и скажи, что на самом деле делает метод add.";

  @TempDir
  private Path cwd;
  private final FakeApprovalPort user = new FakeApprovalPort();
  private final InMemoryAgentCatalogPort agents = new InMemoryAgentCatalogPort();

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void execute_AskingAboutAFile_ReadsItWithTheTool(boolean thinking) throws IOException {
    // Arrange
    writeCalc();
    RecordingTurnOutputPort output = new RecordingTurnOutputPort();
    AgentLoopService service = service(OllamaTestSupport.chatAdapter(BASE_URL), output);

    // Act
    TurnResult result = service.execute(command(QUESTION, thinking));

    // Assert
    report("native, thinking=" + thinking, result, output);
    assertThat(result.status()).isEqualTo(TurnStatus.COMPLETED);
    assertThat(output.toolCalls()).extracting(ToolCall::name).contains("read_file");
    assertThat(output.toolResults()).anyMatch(toolResult -> toolResult.output().contains("a * b"));
    assertThat(result.content()).isNotBlank();
  }

  @Test
  void execute_NamedAgent_IsCalledAndItsAnswerComesBack() throws IOException {
    // Arrange
    writeCalc();
    agents.save(new AgentDefinition("java-reviewer", "Ревьюер Java-кода", "ollama",
        OllamaTestSupport.MODEL, false, List.of(),
        "Ты ревьюер Java-кода. Отвечай списком ошибок.", PermissionMode.PLAN, null, Map.of()),
        null, null);
    RecordingTurnOutputPort output = new RecordingTurnOutputPort();
    AgentLoopService service = service(OllamaTestSupport.chatAdapter(BASE_URL), output);

    // Act
    TurnResult result = service.execute(
        command("Пусть java-reviewer проверит файл Calc.java", false));

    // Assert
    report("named agent", result, output);
    assertThat(output.toolCalls()).extracting(ToolCall::name).contains("agent_run");
    assertThat(output.toolResults()).anySatisfy(answer -> {
      assertThat(answer.toolName()).isEqualTo("agent_run");
      assertThat(answer.error()).isFalse();
      assertThat(answer.output()).contains("[java-reviewer: ");
    });
    assertThat(output.subAgents().values()).anySatisfy(work ->
        assertThat(work.toolCalls()).extracting(ToolCall::name).contains("read_file"));
    assertThat(result.content()).isNotBlank();
  }

  @Test
  void execute_TwoNamedAgents_WriteOneAfterTheOther() throws IOException {
    // Arrange
    writeCalc();
    for (String name : List.of("java-documenter", "test-writer")) {
      agents.save(new AgentDefinition(name, "Пишет файлы", "ollama", OllamaTestSupport.MODEL,
          false, List.of(), "Выполни задачу инструментами и коротко ответь.", null, null,
          Map.of()), null, null);
    }
    RecordingTurnOutputPort output = new RecordingTurnOutputPort();
    AgentLoopService service = service(OllamaTestSupport.chatAdapter(BASE_URL), output);

    // Act
    TurnResult result = service.execute(command("Одновременно, двумя вызовами agent_run в одном "
        + "ответе: пусть java-documenter запишет в doc.md одно предложение о Calc.java, а "
        + "test-writer запишет в tests.md один тест-кейс для Calc.java.", false));

    // Assert
    report("two agents", result, output);
    assertThat(output.toolResults()).filteredOn(ToolResult::error).isEmpty();
    assertThat(output.subAgents()).hasSize(2);
    assertThat(cwd.resolve("doc.md")).isNotEmptyFile();
    assertThat(cwd.resolve("tests.md")).isNotEmptyFile();
  }

  @Test
  void execute_InTextJsonMode_ReadsFileWithAToolBlock() throws IOException {
    // Arrange
    writeCalc();
    RecordingTurnOutputPort output = new RecordingTurnOutputPort();
    AgentLoopService service = service(OllamaTestSupport.chatAdapter(BASE_URL,
        Map.of("qwen3.5", ToolCallModeType.TEXT_JSON)), output);

    // Act
    TurnResult result = service.execute(command(QUESTION, false));

    // Assert
    report("text-json", result, output);
    assertThat(result.status()).isEqualTo(TurnStatus.COMPLETED);
    assertThat(output.toolCalls()).extracting(ToolCall::name).contains("read_file");
    assertThat(output.toolResults()).anyMatch(toolResult -> toolResult.output().contains("a * b"));
    assertThat(result.content()).isNotBlank().doesNotContain("```tool");
  }

  @Test
  void execute_AskingToFixAFile_EditsIt() throws IOException {
    // Arrange
    writeCalc();
    RecordingTurnOutputPort output = new RecordingTurnOutputPort();
    AgentLoopService service = service(OllamaTestSupport.chatAdapter(BASE_URL), output);

    // Act
    TurnResult result = service.execute(command(
        "Исправь метод add в Calc.java, чтобы он возвращал сумму a и b.", false));

    // Assert
    report("edit", result, output);
    assertThat(result.status()).isEqualTo(TurnStatus.COMPLETED);
    assertThat(output.toolCalls()).extracting(ToolCall::name)
        .containsAnyOf("edit_file", "write_file");
    assertThat(Files.readString(cwd.resolve("Calc.java")))
        .containsPattern("return a \\+ b;|return b \\+ a;").doesNotContain("a * b");
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void execute_ChangeInPlanMode_PresentsThePlanAndCarriesItOut(boolean thinking)
      throws IOException {
    // Arrange
    writeCalc();
    RecordingTurnOutputPort output = new RecordingTurnOutputPort();
    AgentLoopService service = service(OllamaTestSupport.chatAdapter(BASE_URL), output);
    user.answer(ApprovalDecision.reject("Добавь в план javadoc для метода add"))
        .answer(ApprovalDecision.alwaysAllow());

    // Act
    TurnResult result = service.execute(new RunAgentTurnCommand(SessionId.newId(), cwd,
        ProviderId.OLLAMA, OllamaTestSupport.MODEL,
        "Исправь метод add в Calc.java, чтобы он возвращал сумму a и b.", thinking, false, true,
        PermissionMode.PLAN, "", false));

    // Assert
    report("plan, thinking=" + thinking, result, output);
    assertThat(result.status()).isEqualTo(TurnStatus.COMPLETED);
    assertThat(user.requests()).extracting(ApprovalRequest::reason)
        .startsWith(ApprovalReason.PLAN, ApprovalReason.PLAN);
    assertThat(Files.readString(cwd.resolve("Calc.java")))
        .containsPattern("return a \\+ b;|return b \\+ a;").contains("/**");
  }

  @Test
  void execute_AskingForAnMcpTool_CallsItOnTheStdioServer() {
    // Arrange
    RecordingTurnOutputPort output = new RecordingTurnOutputPort();
    McpConnector connector = McpTestSupport.connector(
        List.of(McpTestSupport.stdioClient("echo", McpTestSupport.echoServer())),
        new McpStartupReporter(TestTerminals.dumb().terminal()));
    AgentLoopService service = service(OllamaTestSupport.chatAdapter(BASE_URL), output, connector);

    // Act
    TurnResult result;
    try {
      result = service.execute(command(
          "Вызови инструмент echo MCP-сервера с текстом «привет» и перескажи ответ.", false));
    } finally {
      connector.destroy();
    }

    // Assert
    report("mcp", result, output);
    assertThat(result.status()).isEqualTo(TurnStatus.COMPLETED);
    assertThat(output.toolCalls()).extracting(ToolCall::name).contains("mcp__echo__echo");
    assertThat(output.toolResults())
        .anyMatch(toolResult -> toolResult.output().equals("echo: привет\n\ndone"));
  }

  @Test
  void init_SmallProject_WritesInitMdWithBuildCommands() throws IOException {
    // Arrange
    writeCalc();
    Files.writeString(cwd.resolve("build.gradle.kts"), "plugins { java }\n");
    Files.writeString(cwd.resolve("README.md"), "# Calc\n\nСборка: ./gradlew build\n");
    RecordingTurnOutputPort output = new RecordingTurnOutputPort();
    FileInstructionsAdapter instructions =
        new FileInstructionsAdapter(TestProperties.create(cwd.resolve("home"), false));
    InitProjectService service = new InitProjectService(instructions,
        new LocateProjectRulesQueryService(instructions),
        service(OllamaTestSupport.chatAdapter(BASE_URL), output),
        Mappers.getMapper(TurnApplicationMapper.class));

    // Act
    InitProjectResult result = service.execute(new InitProjectCommand(SessionId.newId(), cwd,
        ProviderId.OLLAMA, OllamaTestSupport.MODEL, false, true, false, true,
        PermissionMode.AUTO, false));

    // Assert
    TurnResult turn = result.turn();
    assertThat(turn).isNotNull();
    report("init", turn, output);
    assertThat(result.outcome()).isEqualTo(InitOutcome.AGENT_TURN);
    assertThat(Files.readString(cwd.resolve("INIT.md"))).contains("gradlew");
  }

  private AgentLoopService service(OllamaChatAdapter chatAdapter,
      RecordingTurnOutputPort output) {
    return service(chatAdapter, output, McpTestSupport.noServers());
  }

  private AgentLoopService service(OllamaChatAdapter chatAdapter,
      RecordingTurnOutputPort output, McpConnector mcpConnector) {
    InMemoryConversationPort conversation = new InMemoryConversationPort();
    ChatModelPort chatModel = new RoutingChatModelAdapter(LlmProviderRegistry.of(
        List.of(OllamaTestSupport.providerAdapters(chatAdapter, BASE_URL))));
    HarnessProperties properties = TestProperties.create(cwd.resolve("home"), false);
    ContextMeter meter = new ContextMeter(
        new FixedContextBudgetPort(OllamaTestProperties.NUM_CTX),
        new ContextPolicy(0.8, 0.25, 3.5));
    SpringAiToolExecutorAdapter tools = new SpringAiToolExecutorAdapter(
        List.of(MethodToolCallbackProvider.builder().toolObjects(new FileTools(),
            new ShellTools(properties), new HttpTools(properties), new PlanTools()).build()),
        mcpConnector, Mappers.getMapper(ToolSpecSpringAiMapper.class), properties);
    TurnApplicationMapper mapper = Mappers.getMapper(TurnApplicationMapper.class);
    SessionRegistrar registrar = new SessionRegistrar(new FakeSessionCatalogPort(),
        new InMemorySessionSettingsPort(), new InMemorySessionSettingsPort(),
        Clock.systemUTC());
    SystemPromptBuilder prompt = new SystemPromptBuilder(new FakeInstructionsPort(),
        new InMemoryMemoryPort().catalog(),
        new InMemorySkillCatalogPort().catalog(), new InMemoryKnowledgeCatalogPort().catalog(),
        criteria -> List.of(), new PromptPolicy(8000, 4000, 4000, 4000));
    TurnCancellation cancellation = new TurnCancellation();
    JsonToolCallInspectorAdapter inspector = new JsonToolCallInspectorAdapter();
    InMemoryPermissionSettingsPort settings = new InMemoryPermissionSettingsPort();
    AgentTurns agentTurns = new AgentTurns(inspector, settings, chatModel,
        new FakeAgentEnginePort(), new FakeProviderCatalogPort(), meter, prompt,
        new AgentPolicy(10, 2), Clock.systemUTC(), mapper);
    RunSubAgentService subAgents = new RunSubAgentService(agents.tool(), agentTurns,
        new FakeModelCatalogPort(FakeModelCatalogPort.QWEN), tools, inspector, user,
        new FakeAgentEnginePort(), output, cancellation,
        new InMemorySubAgentRecordPort(), Mappers.getMapper(AgentApplicationMapper.class), 3);
    ToolLoop loop = new ToolLoop(conversation, registrar, chatModel,
        new ToolCallGuard(tools, inspector, settings, user, cancellation, subAgents,
            agents.creator(), new AgentParallelLimit(4)),
        output,
        new ConversationCompactor(conversation, chatModel, meter), prompt, cancellation,
        new AgentPolicy(10, 2), mapper);
    AgentEngineTurn engineTurn = new AgentEngineTurn(new FakeProviderCatalogPort(),
        new FakeAgentEnginePort(), conversation, registrar,
        FakeApprovalPort.consentingGuard(tools, cancellation),
        output, prompt, cancellation,
        mapper);
    return new AgentLoopService(loop, engineTurn,
        new TurnTools(tools, new InMemorySkillCatalogPort().catalog(),
            new InMemoryKnowledgeCatalogPort().catalog(), output,
            agents.tool()), mapper);
  }

  private RunAgentTurnCommand command(String text, boolean thinking) {
    return new RunAgentTurnCommand(SessionId.newId(), cwd, ProviderId.OLLAMA,
        OllamaTestSupport.MODEL, text, thinking, false, true, PermissionMode.AUTO, "", false);
  }

  private void writeCalc() throws IOException {
    Files.writeString(cwd.resolve("Calc.java"), """
        public class Calc {
          public int add(int a, int b) {
            return a * b + 1;
          }
        }
        """);
  }

  private static void report(String scenario, TurnResult result,
      RecordingTurnOutputPort output) {
    System.out.printf(Locale.ROOT, "agent turn, %s: %.1f s, %d completion tokens, tools %s%n",
        scenario, result.elapsed().toMillis() / 1000.0, result.completionTokens(),
        output.toolCalls().stream().map(ToolCall::name).toList());
  }
}
