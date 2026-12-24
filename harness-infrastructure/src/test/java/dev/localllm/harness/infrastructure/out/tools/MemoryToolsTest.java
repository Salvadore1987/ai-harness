package dev.localllm.harness.infrastructure.out.tools;

import java.nio.file.Path;
import java.time.Clock;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mapstruct.factory.Mappers;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;

import dev.localllm.harness.application.fixture.InMemoryMemoryPort;
import dev.localllm.harness.application.fixture.RecordingTurnOutputPort;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.AgentMemory;
import dev.localllm.harness.application.model.MemoryChangeAction;
import dev.localllm.harness.application.model.MemoryEntry;
import dev.localllm.harness.application.model.MemoryScope;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.service.AddMemoryService;
import dev.localllm.harness.application.service.DeleteMemoryService;
import dev.localllm.harness.application.service.ForgetModelMemoryService;
import dev.localllm.harness.application.service.MemoryCatalog;
import dev.localllm.harness.application.service.SaveModelMemoryService;
import dev.localllm.harness.infrastructure.TestProperties;
import dev.localllm.harness.infrastructure.out.file.ProjectDirectoryAdapter;
import dev.localllm.harness.infrastructure.out.mcp.McpTestSupport;
import dev.localllm.harness.infrastructure.out.tools.mapper.MemoryToolMapper;
import dev.localllm.harness.infrastructure.out.tools.mapper.ToolSpecSpringAiMapper;

import static org.assertj.core.api.Assertions.assertThat;

class MemoryToolsTest {

  @TempDir
  private Path root;

  private final InMemoryMemoryPort memory = new InMemoryMemoryPort();
  private final RecordingTurnOutputPort output = new RecordingTurnOutputPort();
  private final SessionId sessionId = SessionId.newId();
  private Path project;
  private SpringAiToolExecutorAdapter executor;

  @BeforeEach
  void setUp() {
    project = root.resolve("app");
    TurnApplicationMapper mapper = Mappers.getMapper(TurnApplicationMapper.class);
    MemoryCatalog catalog = memory.catalog(
        new ProjectDirectoryAdapter(TestProperties.create(root.resolve("home"), false)));
    MemoryTools tools = new MemoryTools(
        new SaveModelMemoryService(
            new AddMemoryService(catalog, Clock.systemUTC(), mapper), output, mapper),
        new ForgetModelMemoryService(
            catalog, new DeleteMemoryService(catalog, memory, mapper), output, mapper),
        Mappers.getMapper(MemoryToolMapper.class));
    executor = new SpringAiToolExecutorAdapter(
        List.of(MethodToolCallbackProvider.builder().toolObjects(tools).build()),
        McpTestSupport.noServers(), Mappers.getMapper(ToolSpecSpringAiMapper.class),
        TestProperties.create(root.resolve("home"), false));
  }

  @Test
  void memorySave_ProjectScope_SavesEntryOfWorkingDirectoryAndReportsIt() {
    // Act
    ToolResult result = call("memory_save",
        "{\"text\":\"Тесты: ./gradlew test\",\"scope\":\"project\"}");

    // Assert
    assertThat(result.error()).isFalse();
    MemoryEntry entry = memory.findAll().getFirst();
    assertThat(entry.scope()).isEqualTo(MemoryScope.PROJECT);
    assertThat(entry.project()).isEqualTo(project);
    assertThat(result.output())
        .isEqualTo("Saved to project memory with id " + entry.id().shortId());
    assertThat(output.memoryChanges()).extracting(change -> change.action())
        .containsExactly(MemoryChangeAction.SAVED);
  }

  @Test
  void memorySave_WithoutScope_SavesGlobalEntry() {
    // Act
    call("memory_save", "{\"text\":\"Отвечай кратко\"}");

    // Assert
    assertThat(memory.findAll()).extracting(MemoryEntry::scope)
        .containsExactly(MemoryScope.GLOBAL);
  }

  @Test
  void memorySave_UnknownScope_ReturnsErrorWithoutSaving() {
    // Act
    ToolResult result = call("memory_save", "{\"text\":\"x\",\"scope\":\"team\"}");

    // Assert
    assertThat(result.error()).isTrue();
    assertThat(result.output()).contains("scope must be global or project");
    assertThat(memory.findAll()).isEmpty();
    assertThat(output.memoryChanges()).isEmpty();
  }

  @Test
  void memoryForget_ShortId_RemovesEntryAndReportsIt() {
    // Arrange
    call("memory_save", "{\"text\":\"Отвечай кратко\"}");
    String shortId = memory.findAll().getFirst().id().shortId();

    // Act
    ToolResult result = call("memory_forget", "{\"id\":\"" + shortId + "\"}");

    // Assert
    assertThat(result.output()).isEqualTo("Forgot " + shortId + ": Отвечай кратко");
    assertThat(memory.findAll()).isEmpty();
    assertThat(output.memoryChanges()).extracting(change -> change.action())
        .containsExactly(MemoryChangeAction.SAVED, MemoryChangeAction.FORGOTTEN);
  }

  @Test
  void memoryForget_UnknownId_ReturnsError() {
    // Act
    ToolResult result = call("memory_forget", "{\"id\":\"12345678\"}");

    // Assert
    assertThat(result.error()).isTrue();
  }

  @Test
  void memoryTools_OfAgent_UseTheScopeOfItsFileAndReachOnlyItsEntries() {
    // Arrange
    AgentMemory lead = new AgentMemory("lead", MemoryScope.PROJECT);
    call("memory_save", "{\"text\":\"общий факт\"}");
    MemoryEntry shared = memory.findAll().getFirst();

    // Act
    ToolResult saved = call("memory_save", "{\"text\":\"свой\",\"scope\":\"global\"}", lead);
    ToolResult foreign = call("memory_forget", "{\"id\":\"" + shared.id() + "\"}", lead);

    // Assert
    assertThat(saved.output()).startsWith("Saved to project memory");
    assertThat(foreign.error()).isTrue();
    MemoryEntry own = memory.findAll().stream()
        .filter(entry -> "lead".equals(entry.agent())).findFirst().orElseThrow();
    assertThat(own.project()).isEqualTo(project);
    assertThat(call("memory_forget", "{\"id\":\"" + own.id().shortId() + "\"}", lead).error())
        .isFalse();
    assertThat(memory.findAll()).containsExactly(shared);
  }

  private ToolResult call(String name, String argumentsJson) {
    return call(name, argumentsJson, null);
  }

  private ToolResult call(String name, String argumentsJson, AgentMemory agent) {
    return executor.execute(new ToolCall("c1", name, argumentsJson), sessionId, project, agent);
  }
}
