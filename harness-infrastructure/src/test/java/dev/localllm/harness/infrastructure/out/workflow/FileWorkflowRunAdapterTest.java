package dev.localllm.harness.infrastructure.out.workflow;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mapstruct.factory.Mappers;
import tools.jackson.databind.json.JsonMapper;

import dev.localllm.harness.application.exception.WorkflowNodeFailedException.Reason;
import dev.localllm.harness.application.exception.WorkflowRunBusyException;
import dev.localllm.harness.application.fixture.WorkflowFixtures;
import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.MemoryScope;
import dev.localllm.harness.application.model.NodeEvent;
import dev.localllm.harness.application.model.NodeFailure;
import dev.localllm.harness.application.model.NodeState;
import dev.localllm.harness.application.model.NodeStatus;
import dev.localllm.harness.application.model.PermissionMode;
import dev.localllm.harness.application.model.StoredAgent;
import dev.localllm.harness.application.model.StoredWorkflow;
import dev.localllm.harness.application.model.TokenUsage;
import dev.localllm.harness.application.model.SubAgentCall;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.WorkflowDefinition;
import dev.localllm.harness.application.model.WorkflowNode;
import dev.localllm.harness.application.model.WorkflowNodeType;
import dev.localllm.harness.application.model.WorkflowPosition;
import dev.localllm.harness.application.model.WorkflowRun;
import dev.localllm.harness.application.model.WorkflowRunId;
import dev.localllm.harness.application.model.WorkflowRunStatus;
import dev.localllm.harness.application.model.WorkflowScope;
import dev.localllm.harness.application.port.out.WorkflowRunPort;
import dev.localllm.harness.infrastructure.TestProperties;
import dev.localllm.harness.infrastructure.out.file.PrivateFiles;
import dev.localllm.harness.infrastructure.out.workflow.mapper.WorkflowFileMapper;
import dev.localllm.harness.infrastructure.out.workflow.mapper.WorkflowRunFileMapperImpl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FileWorkflowRunAdapterTest {

  @TempDir
  private Path home;

  private FileWorkflowRunAdapter adapter;

  @BeforeEach
  void setUp() {
    adapter = adapter();
  }

  @Test
  void save_FullRun_ComesBackTheSameInAnotherProcess() throws IOException {
    // Arrange
    WorkflowRun run = run(WorkflowRunStatus.FAILED);

    // Act
    adapter.save(run);

    // Assert
    assertThat(adapter().find(run.id())).contains(run);
    Path file = folder(run).resolve("run.json");
    assertThat(Files.getPosixFilePermissions(file)).isEqualTo(PrivateFiles.OWNER_ONLY);
    assertThat(Files.list(folder(run))).containsExactly(file);
  }

  @Test
  void save_RunWithAnAgent_KeepsTheCopyOfItsFile() {
    // Arrange
    StoredAgent agent = new StoredAgent("reviewer", WorkflowScope.PROJECT,
        Path.of("/work/app/.harness/agents/reviewer.md"),
        new AgentDefinition("reviewer", "Ревьюер", "ollama", "m", true, List.of("review"),
            "Роль\n", PermissionMode.PLAN, MemoryScope.GLOBAL, Map.of("color", "red")),
        null, "r7");
    StoredWorkflow workflow = new StoredWorkflow("test", WorkflowScope.PROJECT,
        WorkflowFixtures.workflow("a",
            WorkflowFixtures.agentNode("reviewer", Map.of("done", List.of("end")))),
        null, "r2", false);
    WorkflowRun run =
        run(WorkflowRunStatus.FAILED).reloaded(workflow, Map.of("reviewer", agent));

    // Act
    adapter.save(run);

    // Assert
    assertThat(adapter().find(run.id())).contains(run);
  }

  @Test
  void find_SnapshotWithoutAgents_IsRead() throws IOException {
    // Arrange: runs without agents look like those written before agents existed
    WorkflowRun run = run(WorkflowRunStatus.COMPLETED);
    adapter.save(run);

    // Act & Assert
    assertThat(Files.readString(folder(run).resolve("run.json"))).doesNotContain("agents");
    assertThat(adapter.find(run.id())).get().extracting(WorkflowRun::agents)
        .isEqualTo(Map.of());
  }

  @Test
  void find_RunningRun_IsInterruptedOnceNobodyHoldsItsLock() {
    // Arrange
    WorkflowRun run = run(WorkflowRunStatus.RUNNING);

    // Act & Assert
    try (WorkflowRunPort.Lock _ = adapter.lock(run.id())) {
      adapter.save(run);
      assertThat(adapter.find(run.id())).contains(run);
      assertThatThrownBy(() -> adapter.lock(run.id()))
          .isInstanceOf(WorkflowRunBusyException.class);
      assertThatThrownBy(() -> adapter.delete(run.id()))
          .isInstanceOf(WorkflowRunBusyException.class);
    }
    assertThat(adapter.find(run.id()))
        .contains(run.withStatus(WorkflowRunStatus.INTERRUPTED, null));
  }

  @Test
  void lock_HeldByAnotherProcess_IsBusyUntilThatProcessIsLost() throws Exception {
    // Arrange
    WorkflowRun run = run(WorkflowRunStatus.RUNNING);
    adapter.save(run);
    Process other = new ProcessBuilder(
        Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-cp",
        System.getProperty("java.class.path"), LockHolder.class.getName(),
        folder(run).resolve("run.lock").toString())
        .redirectError(ProcessBuilder.Redirect.DISCARD).start();
    try {
      assertThat(other.getInputStream().read()).isEqualTo('L');

      // Act & Assert
      assertThat(adapter.find(run.id())).contains(run);
      assertThatThrownBy(() -> adapter.lock(run.id()))
          .isInstanceOf(WorkflowRunBusyException.class);
    } finally {
      other.destroyForcibly().waitFor();
    }
    assertThat(adapter.find(run.id())).get().extracting(WorkflowRun::status)
        .isEqualTo(WorkflowRunStatus.INTERRUPTED);
  }

  @Test
  void events_AfterATornLine_KeepTheOthers() throws IOException {
    // Arrange
    WorkflowRunId id = WorkflowRunId.newId();
    NodeEvent thinking =
        new NodeEvent("a", 1, NodeEvent.Kind.THINKING, "line\nbreak", null, null, null,
            new SubAgentCall("s2", "s1", "researcher"));
    NodeEvent call = new NodeEvent("a", 1, NodeEvent.Kind.TOOL_CALL, null,
        new ToolCall("c", "read_file", "{\"path\":\"a\"}"), null, null, null);
    NodeEvent result = new NodeEvent("a", 1, NodeEvent.Kind.TOOL_RESULT, null, null,
        new ToolResult("c", "read_file", "текст", false, true, Duration.ofMillis(7)), null, null);
    NodeEvent failure = new NodeEvent("a", 1, NodeEvent.Kind.FAILURE, null, null, null,
        new NodeFailure(Reason.VISIT_LIMIT, "The node may be visited 3 times"), null);
    NodeEvent old = new NodeEvent("a", 1, NodeEvent.Kind.CONTENT, "x", null, null, null, null);

    // Act
    adapter.append(id, thinking);
    adapter.append(id, call);
    Files.write(home.resolve("workflow-runs/" + id + "/events.jsonl"),
        new byte[] {'\n', '{', '"', (byte) 0xD1}, StandardOpenOption.APPEND);
    Files.writeString(home.resolve("workflow-runs/" + id + "/events.jsonl"),
        "\n{\"node\":\"a\",\"visit\":1,\"kind\":\"CONTENT\",\"text\":\"x\"}\n",
        StandardOpenOption.APPEND);
    adapter.append(id, result);
    adapter.append(id, failure);

    // Assert
    assertThat(adapter.events(id)).containsExactly(thinking, call, old, result, failure);
  }

  @Test
  void list_Runs_NewestFirstWithoutBrokenOnes() throws IOException {
    // Arrange
    // Ids of one millisecond have no order, so these are of two different ones.
    WorkflowRun older =
        withId(run(WorkflowRunStatus.WAITING), "01a29700-0000-7000-8000-000000000000");
    WorkflowRun newer =
        withId(run(WorkflowRunStatus.COMPLETED), "01a29700-0001-7000-8000-000000000000");
    WorkflowRun broken = run(WorkflowRunStatus.COMPLETED);
    adapter.save(newer);
    adapter.save(older);
    adapter.save(broken);
    Files.writeString(folder(broken).resolve("run.json"), "{\"id\":", StandardCharsets.UTF_8);
    Files.createDirectories(home.resolve("workflow-runs/other"));

    // Act & Assert
    assertThat(adapter.list()).containsExactly(newer, older);
  }

  @Test
  void delete_Run_RemovesItsFolder() {
    // Arrange
    WorkflowRun run = run(WorkflowRunStatus.COMPLETED);
    adapter.save(run);
    adapter.append(run.id(), new NodeEvent("a", 1, NodeEvent.Kind.CONTENT, "x", null, null, null,
        null));

    // Act & Assert
    assertThat(adapter.delete(run.id())).isTrue();
    assertThat(folder(run)).doesNotExist();
    assertThat(adapter.delete(run.id())).isFalse();
    assertThat(adapter.find(run.id())).isEmpty();
    assertThat(adapter.events(run.id())).isEmpty();
  }

  private Path folder(WorkflowRun run) {
    return home.resolve("workflow-runs").resolve(run.id().toString());
  }

  private FileWorkflowRunAdapter adapter() {
    return new FileWorkflowRunAdapter(TestProperties.create(home, false),
        JsonMapper.builder().build(),
        new WorkflowRunFileMapperImpl(Mappers.getMapper(WorkflowFileMapper.class)));
  }

  private static WorkflowRun withId(WorkflowRun run, String id) {
    return new WorkflowRun(new WorkflowRunId(UUID.fromString(id)), run.definition(),
        run.agents(), run.scope(), run.revision(), run.workingDirectory(),
        run.input(), run.status(), run.active(), run.nodes(), run.result(), run.startedAt(),
        run.finishedAt());
  }

  private static WorkflowRun run(WorkflowRunStatus status) {
    WorkflowNode agent = new WorkflowNode(WorkflowNodeType.AGENT, "ollama", "qwen3.5:27b", true,
        List.of("read_file"), "Do {{input}}", Map.of("done", List.of("ask")), 5,
        new WorkflowPosition(1, 2.5), null);
    WorkflowNode decision = new WorkflowNode(WorkflowNodeType.DECISION, null, null, false,
        List.of(), "Ok?", Map.of("yes", List.of("end")), null, null, null);
    return new WorkflowRun(WorkflowRunId.newId(),
        new WorkflowDefinition("flow", "Текст", "a", Map.of("a", agent, "ask", decision)),
        Map.of(), WorkflowScope.PROJECT, "r1", Path.of("/work/app"), "task", status, List.of("a"),
        Map.of("a", new NodeState(NodeStatus.FAILED, 4, 2, null, "answer", "done",
                new TokenUsage(3, 4), Duration.ofMillis(1500),
                new NodeFailure(Reason.VISIT_LIMIT, "enough")),
            "ask", new NodeState(NodeStatus.COMPLETED, 1, 0, "Ok?", "", "yes", null, null, null)),
        null, Instant.parse("2026-12-20T10:00:00.123Z"), Instant.parse("2026-12-20T10:05:00Z"));
  }

  /** Another process that holds the lock of a run until it is killed. */
  static final class LockHolder {

    private LockHolder() {
    }

    /**
     * Locks the file, reports it and waits.
     *
     * @param args the lock file
     * @throws Exception if the file cannot be locked
     */
    public static void main(String[] args) throws Exception {
      try (FileChannel channel = FileChannel.open(Path.of(args[0]),
          StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
        channel.lock();
        System.out.print('L');
        System.out.flush();
        Thread.sleep(Duration.ofMinutes(1));
      }
    }
  }
}
