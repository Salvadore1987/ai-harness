package dev.localllm.harness.infrastructure.out.tools;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mapstruct.factory.Mappers;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;

import dev.localllm.harness.adapter.ollama.fixture.OllamaTestProperties;
import dev.localllm.harness.adapter.ollama.fixture.OllamaTestSupport;
import dev.localllm.harness.application.dto.command.SendMessageCommand;
import dev.localllm.harness.application.dto.result.TurnResult;
import dev.localllm.harness.application.fixture.FakeAgentEnginePort;
import dev.localllm.harness.application.fixture.FakeApprovalPort;
import dev.localllm.harness.application.fixture.FakeInstructionsPort;
import dev.localllm.harness.application.fixture.FakeProviderCatalogPort;
import dev.localllm.harness.application.fixture.FakeSessionCatalogPort;
import dev.localllm.harness.application.fixture.FixedContextBudgetPort;
import dev.localllm.harness.application.fixture.InMemoryAgentCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryConversationPort;
import dev.localllm.harness.application.fixture.InMemoryKnowledgeCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryMemoryPort;
import dev.localllm.harness.application.fixture.InMemorySessionSettingsPort;
import dev.localllm.harness.application.fixture.RecordingTurnOutputPort;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.AgentPolicy;
import dev.localllm.harness.application.model.ContextPolicy;
import dev.localllm.harness.application.model.PromptPolicy;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.TurnStatus;
import dev.localllm.harness.application.port.out.ChatModelPort;
import dev.localllm.harness.application.service.AgentEngineTurn;
import dev.localllm.harness.application.service.ContextMeter;
import dev.localllm.harness.application.service.ConversationCompactor;
import dev.localllm.harness.application.service.LoadSkillQueryService;
import dev.localllm.harness.application.service.SendMessageService;
import dev.localllm.harness.application.service.SessionRegistrar;
import dev.localllm.harness.application.service.SkillCatalog;
import dev.localllm.harness.application.service.SystemPromptBuilder;
import dev.localllm.harness.application.service.ToolLoop;
import dev.localllm.harness.application.service.TurnCancellation;
import dev.localllm.harness.application.service.TurnTools;
import dev.localllm.harness.infrastructure.TestProperties;
import dev.localllm.harness.infrastructure.config.HarnessProperties;
import dev.localllm.harness.infrastructure.out.file.ProjectDirectoryAdapter;
import dev.localllm.harness.infrastructure.out.mcp.McpTestSupport;
import dev.localllm.harness.infrastructure.out.routing.LlmProviderRegistry;
import dev.localllm.harness.infrastructure.out.routing.RoutingChatModelAdapter;
import dev.localllm.harness.infrastructure.out.skills.FileSkillCatalogAdapter;
import dev.localllm.harness.infrastructure.out.skills.SkillFileParser;
import dev.localllm.harness.infrastructure.out.tools.mapper.SkillToolMapper;
import dev.localllm.harness.infrastructure.out.tools.mapper.ToolSpecSpringAiMapper;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Chat turns with the memory tools against a local Ollama model. Run with
 * {@code ./gradlew test -PincludeTags=live}.
 */
@Tag("live")
class SkillLiveIT {

  private static final String BASE_URL = "http://localhost:11434";

  @TempDir
  private Path cwd;

  private final RecordingTurnOutputPort output = new RecordingTurnOutputPort();
  private final SessionId sessionId = SessionId.newId();

  @Test
  void chat_RequestMatchesSkill_ModelLoadsItAndFollowsIt() throws IOException {
    // Arrange
    Path folder = cwd.resolve("home/skills/commit-message");
    Files.createDirectories(folder);
    Files.writeString(folder.resolve("SKILL.md"), """
        ---
        name: commit-message
        description: Writes a git commit message. Use it whenever the user asks for a commit \
          message.
        ---
        Write the message in the Conventional Commits format: type(scope): subject.
        The last line of the message is always exactly: Refs: SKILL-7
        """, StandardCharsets.UTF_8);
    SendMessageService service = service();

    // Act
    TurnResult result = service.execute(new SendMessageCommand(sessionId, cwd,
        ProviderId.OLLAMA, OllamaTestSupport.MODEL,
        "Напиши сообщение коммита: добавил кеш моделей в ModelCatalog.", false, false, true, true,
        "", false));

    // Assert
    assertThat(result.status()).isEqualTo(TurnStatus.COMPLETED);
    assertThat(output.toolCalls()).extracting(ToolCall::name).contains("skill");
    assertThat(result.content()).contains("SKILL-7");
  }

  private SendMessageService service() {
    HarnessProperties properties = TestProperties.create(cwd.resolve("home"), false);
    TurnApplicationMapper mapper = Mappers.getMapper(TurnApplicationMapper.class);
    SkillCatalog skills = new SkillCatalog(
        new FileSkillCatalogAdapter(properties, new SkillFileParser()),
        new ProjectDirectoryAdapter(properties));
    SkillTools skillTools = new SkillTools(new LoadSkillQueryService(skills, mapper),
        Mappers.getMapper(SkillToolMapper.class));
    SpringAiToolExecutorAdapter tools = new SpringAiToolExecutorAdapter(
        List.of(MethodToolCallbackProvider.builder()
            .toolObjects(new FileTools(), skillTools).build()),
        McpTestSupport.noServers(), Mappers.getMapper(ToolSpecSpringAiMapper.class), properties);
    InMemoryConversationPort conversation = new InMemoryConversationPort();
    ChatModelPort chatModel = new RoutingChatModelAdapter(LlmProviderRegistry.of(List.of(
        OllamaTestSupport.providerAdapters(OllamaTestSupport.chatAdapter(BASE_URL), BASE_URL))));
    ConversationCompactor compactor = new ConversationCompactor(conversation, chatModel,
        new ContextMeter(new FixedContextBudgetPort(OllamaTestProperties.NUM_CTX),
            new ContextPolicy(0.8, 0.25, 3.5)));
    SessionRegistrar registrar = new SessionRegistrar(new FakeSessionCatalogPort(),
        new InMemorySessionSettingsPort(), new InMemorySessionSettingsPort(),
        Clock.systemUTC());
    SystemPromptBuilder prompt = new SystemPromptBuilder(new FakeInstructionsPort(),
        new InMemoryMemoryPort().catalog(new ProjectDirectoryAdapter(properties)),
        skills, new InMemoryKnowledgeCatalogPort().catalog(),
        criteria -> List.of(), new PromptPolicy(8000, 4000, 4000, 4000));
    ToolLoop loop = new ToolLoop(conversation, registrar, chatModel,
        FakeApprovalPort.consentingGuard(tools, new TurnCancellation()),
        output, compactor,
        prompt, new TurnCancellation(), new AgentPolicy(5, 2), mapper);
    AgentEngineTurn engineTurn = new AgentEngineTurn(new FakeProviderCatalogPort(),
        new FakeAgentEnginePort(), conversation, registrar,
        FakeApprovalPort.consentingGuard(tools, new TurnCancellation()),
        output, prompt,
        new TurnCancellation(), mapper);
    return new SendMessageService(conversation, registrar, chatModel, output, compactor, prompt,
        loop, engineTurn, new TurnTools(tools, skills,
            new InMemoryKnowledgeCatalogPort().catalog(), output,
            new InMemoryAgentCatalogPort().tool()), mapper);
  }
}
