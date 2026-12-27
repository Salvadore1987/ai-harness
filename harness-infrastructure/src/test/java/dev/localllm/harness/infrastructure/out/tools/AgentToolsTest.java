package dev.localllm.harness.infrastructure.out.tools;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mapstruct.factory.Mappers;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;

import dev.localllm.harness.application.dto.query.NewAgentCriteria;
import dev.localllm.harness.application.exception.HarnessException;
import dev.localllm.harness.application.fixture.FakeProviderCatalogPort;
import dev.localllm.harness.application.fixture.InMemorySkillCatalogPort;
import dev.localllm.harness.application.model.AgentFile;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.service.AgentCatalog;
import dev.localllm.harness.application.service.AgentValidator;
import dev.localllm.harness.application.service.CreateAgentService;
import dev.localllm.harness.infrastructure.TestProperties;
import dev.localllm.harness.infrastructure.config.HarnessProperties;
import dev.localllm.harness.infrastructure.out.agents.AgentFileParser;
import dev.localllm.harness.infrastructure.out.agents.AgentFileWriter;
import dev.localllm.harness.infrastructure.out.agents.FileAgentCatalogAdapter;
import dev.localllm.harness.infrastructure.out.agents.JsonAgentDraftAdapter;
import dev.localllm.harness.infrastructure.out.agents.mapper.AgentFileMapper;
import dev.localllm.harness.infrastructure.out.file.ProjectDirectoryAdapter;
import dev.localllm.harness.infrastructure.out.mcp.McpTestSupport;
import dev.localllm.harness.infrastructure.out.tools.mapper.ToolSpecSpringAiMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** {@code agent_create} with real files: what the user is shown is what the tool writes. */
class AgentToolsTest {

  private static final String REVIEWER = """
      {"name":"reviewer","description":"Reviews: Java","provider":"ollama",\
      "model":"qwen3.5:27b","systemPrompt":"You review code.\\nBe brief.","thinking":true,\
      "skills":["style",null],"permissionMode":"plan","memory":"user"}""";

  @TempDir
  private Path root;
  private Path project;
  private CreateAgentService service;
  private SpringAiToolExecutorAdapter executor;

  @BeforeEach
  void setUp() {
    project = root.resolve("app");
    HarnessProperties properties = TestProperties.create(root.resolve("home"), false);
    AgentFileMapper mapper = Mappers.getMapper(AgentFileMapper.class);
    FileAgentCatalogAdapter files = new FileAgentCatalogAdapter(
        properties, new AgentFileParser(mapper), new AgentFileWriter(mapper));
    FakeProviderCatalogPort providers =
        new FakeProviderCatalogPort(FakeProviderCatalogPort.OLLAMA);
    service = new CreateAgentService(new JsonAgentDraftAdapter(mapper),
        new AgentCatalog(files, new ProjectDirectoryAdapter(properties)), files,
        new AgentValidator(providers,
            new InMemorySkillCatalogPort().global("style", "d", "b").catalog()), providers);
    executor = new SpringAiToolExecutorAdapter(
        List.of(MethodToolCallbackProvider.builder()
            .toolObjects(new AgentTools(service, mapper)).build()),
        McpTestSupport.noServers(), Mappers.getMapper(ToolSpecSpringAiMapper.class), properties);
  }

  @ParameterizedTest
  @CsvSource({"'', app/.harness/agents", "project, app/.harness/agents", "global, home/agents"})
  void agentCreate_ValidAgent_WritesTheFileThatWasShown(String scope, String directory)
      throws IOException {
    // Arrange
    ToolCall call = call(scope, REVIEWER);

    // Act
    AgentFile shown = service.preview(new NewAgentCriteria(call, project));
    boolean writtenBefore = Files.exists(shown.file());
    ToolResult result = execute(call);

    // Assert
    assertThat(writtenBefore).isFalse();
    assertThat(result.error()).as(result.output()).isFalse();
    assertThat(shown.file()).isEqualTo(root.resolve(directory).resolve("reviewer.md"));
    assertThat(result.output()).contains(shown.file().toString());
    assertThat(shown.file()).content().isEqualTo(shown.text()).contains("name: reviewer\n",
        "- style\n", "permissionMode: plan\n", "memory: user\n", "thinking: true\n")
        .endsWith("---\nYou review code.\nBe brief.");
  }

  @ParameterizedTest
  @CsvSource({"'', home/agents", "project, app/.harness/agents"})
  void agentCreate_ScopeInsideTheDefinition_IsUsedUnlessTheCallHasOne(String scope,
      String directory) {
    // Arrange
    ToolCall call = call(scope, REVIEWER.replaceFirst("\\{", "{\"scope\":\"global\","));

    // Act
    AgentFile shown = service.preview(new NewAgentCriteria(call, project));
    ToolResult result = execute(call);

    // Assert
    assertThat(result.error()).as(result.output()).isFalse();
    assertThat(shown.file()).isEqualTo(root.resolve(directory).resolve("reviewer.md")).exists();
  }

  @Test
  void agentCreate_NameIsTaken_KeepsTheFile() throws IOException {
    // Arrange
    Path file = project.resolve(".harness/agents/reviewer.md");
    Files.createDirectories(file.getParent());
    Files.writeString(file, "mine");

    // Act
    ToolResult result = execute(call("project", REVIEWER));

    // Assert
    assertThat(result.error()).isTrue();
    assertThat(result.output()).contains("already exists");
    assertThat(file).hasContent("mine");
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', textBlock = """
      project | {}                                         | field_required description
      project | {"name":"../x"}                            | invalid_name ../x
      project | {"name":"a","permissionMode":"everything"} | invalid_value permissionMode
      project | {"name":"a","memory":"team"}               | invalid_value memory
      project | {"name":"a","skills":["none"]}             | unknown_skill none
      project | {"name":"a","provider":""}                 | ollama (
      project | {"name":"a","thinking":"maybe"}            | definition must be an object
      project | "text"                                     | definition must be an object
      team    | {"name":"a"}                               | scope is project or global
      """)
  void preview_Mistake_TellsTheModelWhatToFix(String scope, String definition, String reason) {
    // Act & Assert
    assertThatThrownBy(() -> service.preview(
        new NewAgentCriteria(call(scope, definition), project)))
        .isInstanceOf(HarnessException.class).hasMessageContaining(reason);
  }

  @Test
  void available_AgentCreate_DescribesTheFieldsOfTheAgent() {
    // Act
    String schema = executor.available().getFirst().inputSchema();

    // Assert
    assertThat(schema).contains("\"systemPrompt\"", "acceptEdits", "When to call the agent")
        .containsPattern("\"required\" ?: ?\\[ ?\"definition\" ?]")
        .containsPattern("\"required\" ?: ?\\[ ?\"description\", ?\"model\", ?\"name\", ?"
            + "\"provider\", ?\"systemPrompt\" ?]");
  }

  private ToolResult execute(ToolCall call) {
    return executor.execute(call, SessionId.newId(), project, null);
  }

  private static ToolCall call(String scope, String definition) {
    return new ToolCall("c", "agent_create",
        "{\"scope\":\"" + scope + "\",\"definition\":" + definition + "}");
  }
}
