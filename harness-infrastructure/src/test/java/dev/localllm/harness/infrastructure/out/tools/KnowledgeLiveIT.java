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
import tools.jackson.databind.json.JsonMapper;

import dev.localllm.harness.adapter.ollama.config.OllamaProperties;
import dev.localllm.harness.adapter.ollama.fixture.OllamaTestProperties;
import dev.localllm.harness.adapter.ollama.fixture.OllamaTestSupport;
import dev.localllm.harness.application.dto.command.CreateCollectionCommand;
import dev.localllm.harness.application.dto.command.IndexCollectionCommand;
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
import dev.localllm.harness.application.fixture.InMemoryMemoryPort;
import dev.localllm.harness.application.fixture.InMemorySessionSettingsPort;
import dev.localllm.harness.application.fixture.InMemorySessionTranscriptPort;
import dev.localllm.harness.application.fixture.InMemorySkillCatalogPort;
import dev.localllm.harness.application.fixture.RecordingTurnOutputPort;
import dev.localllm.harness.application.mapper.KnowledgeApplicationMapper;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.AgentPolicy;
import dev.localllm.harness.application.model.ContextPolicy;
import dev.localllm.harness.application.model.KnowledgeScope;
import dev.localllm.harness.application.model.PromptPolicy;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.TurnStatus;
import dev.localllm.harness.application.port.in.SearchKnowledgeQuery;
import dev.localllm.harness.application.port.out.ChatModelPort;
import dev.localllm.harness.application.port.out.EmbeddingPort;
import dev.localllm.harness.application.service.AgentEngineTurn;
import dev.localllm.harness.application.service.ContextMeter;
import dev.localllm.harness.application.service.ConversationCompactor;
import dev.localllm.harness.application.service.CreateCollectionService;
import dev.localllm.harness.application.service.IndexCollectionService;
import dev.localllm.harness.application.service.KnowledgeCatalog;
import dev.localllm.harness.application.service.KnowledgeIndexer;
import dev.localllm.harness.application.service.SearchKnowledgeQueryService;
import dev.localllm.harness.application.service.SendMessageService;
import dev.localllm.harness.application.service.SessionRegistrar;
import dev.localllm.harness.application.service.SkillCatalog;
import dev.localllm.harness.application.service.SystemPromptBuilder;
import dev.localllm.harness.application.service.TextChunker;
import dev.localllm.harness.application.service.ToolLoop;
import dev.localllm.harness.application.service.TurnCancellation;
import dev.localllm.harness.application.service.TurnTools;
import dev.localllm.harness.infrastructure.TestProperties;
import dev.localllm.harness.infrastructure.config.HarnessProperties;
import dev.localllm.harness.infrastructure.out.file.ProjectDirectoryAdapter;
import dev.localllm.harness.infrastructure.out.knowledge.FileDocumentSourceAdapter;
import dev.localllm.harness.infrastructure.out.knowledge.FileKnowledgeCatalogAdapter;
import dev.localllm.harness.infrastructure.out.knowledge.FileVectorIndexAdapter;
import dev.localllm.harness.infrastructure.out.knowledge.mapper.KnowledgeFileMapper;
import dev.localllm.harness.infrastructure.out.mcp.McpTestSupport;
import dev.localllm.harness.infrastructure.out.routing.LlmProviderRegistry;
import dev.localllm.harness.infrastructure.out.routing.RoutingChatModelAdapter;
import dev.localllm.harness.infrastructure.out.tools.mapper.KnowledgeToolMapper;
import dev.localllm.harness.infrastructure.out.tools.mapper.ToolSpecSpringAiMapper;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A chat question about an indexed document against a local Ollama model. Run with
 * {@code ./gradlew test -PincludeTags=live}.
 */
@Tag("live")
class KnowledgeLiveIT {

  private static final String BASE_URL = "http://localhost:11434";

  @TempDir
  private Path cwd;

  private final RecordingTurnOutputPort output = new RecordingTurnOutputPort();
  private final SessionId sessionId = SessionId.newId();

  @Test
  void chat_QuestionAboutIndexedDocument_ModelSearchesBeforeItAnswers() throws IOException {
    // Arrange
    Path docs = Files.createDirectories(cwd.resolve("docs"));
    Files.writeString(docs.resolve("release.md"), """
        # Выпуск версии
        Релиз проекта Ласточка собирают по четвергам. Кодовое слово для запуска сборки — \
        «янтарь-42», его вводит дежурный инженер.
        """, StandardCharsets.UTF_8);
    Files.writeString(docs.resolve("office.md"), """
        # Офис
        Кухня находится на втором этаже, пропуск выдаёт охрана.
        """, StandardCharsets.UTF_8);
    SendMessageService service = service(docs);

    // Act
    TurnResult result = service.execute(new SendMessageCommand(sessionId, cwd,
        ProviderId.OLLAMA, OllamaTestSupport.MODEL,
        "Какое кодовое слово запускает сборку релиза Ласточки?", false, false, true, true,
        "", false));

    // Assert
    assertThat(result.status()).isEqualTo(TurnStatus.COMPLETED);
    assertThat(output.toolCalls()).extracting(ToolCall::name).contains("knowledge_search");
    assertThat(result.content()).containsIgnoringCase("янтарь-42");
  }

  private SendMessageService service(Path docs) {
    HarnessProperties properties = TestProperties.create(cwd.resolve("home"), false);
    TurnApplicationMapper mapper = Mappers.getMapper(TurnApplicationMapper.class);
    KnowledgeApplicationMapper knowledgeMapper =
        Mappers.getMapper(KnowledgeApplicationMapper.class);
    KnowledgeFileMapper fileMapper = Mappers.getMapper(KnowledgeFileMapper.class);
    FileKnowledgeCatalogAdapter catalogPort =
        new FileKnowledgeCatalogAdapter(properties, JsonMapper.builder().build(), fileMapper);
    FileVectorIndexAdapter index =
        new FileVectorIndexAdapter(properties, JsonMapper.builder().build(), fileMapper);
    KnowledgeCatalog knowledge =
        new KnowledgeCatalog(catalogPort, new ProjectDirectoryAdapter(properties));
    EmbeddingPort embedding = OllamaTestSupport.embeddingAdapter(BASE_URL,
        new OllamaProperties.Knowledge(OllamaTestProperties.EMBEDDING_MODEL, 32, "", ""));
    InMemoryConversationPort conversation = new InMemoryConversationPort();
    FileDocumentSourceAdapter sources = new FileDocumentSourceAdapter(
        properties, new InMemorySessionTranscriptPort(conversation));
    new CreateCollectionService(knowledge, catalogPort, sources, embedding, knowledgeMapper)
        .execute(new CreateCollectionCommand("docs", KnowledgeScope.GLOBAL, cwd, List.of(docs)));
    new IndexCollectionService(knowledge, new KnowledgeIndexer(catalogPort, index, sources,
        embedding, new TextChunker(), new TurnCancellation(), output, knowledgeMapper))
        .execute(new IndexCollectionCommand("docs", cwd));
    SearchKnowledgeQuery search =
        new SearchKnowledgeQueryService(knowledge, index, embedding, knowledgeMapper);
    KnowledgeTools knowledgeTools =
        new KnowledgeTools(search, Mappers.getMapper(KnowledgeToolMapper.class));
    SkillCatalog skills = new InMemorySkillCatalogPort().catalog();
    SpringAiToolExecutorAdapter tools = new SpringAiToolExecutorAdapter(
        List.of(MethodToolCallbackProvider.builder()
            .toolObjects(new FileTools(), knowledgeTools).build()),
        McpTestSupport.noServers(), Mappers.getMapper(ToolSpecSpringAiMapper.class), properties);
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
        skills, knowledge,
        search, new PromptPolicy(8000, 4000, 4000, 4000));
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
            knowledge, output,
            new InMemoryAgentCatalogPort().tool()), mapper);
  }
}
