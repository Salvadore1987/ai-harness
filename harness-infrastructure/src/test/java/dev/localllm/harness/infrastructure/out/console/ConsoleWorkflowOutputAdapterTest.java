package dev.localllm.harness.infrastructure.out.console;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import dev.localllm.harness.application.exception.WorkflowNodeFailedException.Reason;
import dev.localllm.harness.application.fixture.RecordingWorkflowOutputPort;
import dev.localllm.harness.application.model.NodeEvent;
import dev.localllm.harness.application.model.NodeFailure;
import dev.localllm.harness.application.model.NodeState;
import dev.localllm.harness.application.model.NodeStatus;
import dev.localllm.harness.application.model.VisitLoop;
import dev.localllm.harness.application.model.WorkflowDefinition;
import dev.localllm.harness.application.model.WorkflowNode;
import dev.localllm.harness.application.model.WorkflowNodeType;
import dev.localllm.harness.application.model.WorkflowRun;
import dev.localllm.harness.application.model.WorkflowRunId;
import dev.localllm.harness.application.model.WorkflowRunStatus;
import dev.localllm.harness.infrastructure.TestTerminals;

import static org.assertj.core.api.Assertions.assertThat;

class ConsoleWorkflowOutputAdapterTest {

  @Test
  void onNodeEvent_FragmentsOfParallelNodes_ArePrintedAsWholeLinesOfTheirNode() {
    // Arrange
    ByteArrayOutputStream stderr = new ByteArrayOutputStream();
    ConsoleWorkflowOutputAdapter adapter = new ConsoleWorkflowOutputAdapter(
        TestTerminals.dumb().terminal(), new PrintStream(stderr, true, StandardCharsets.UTF_8),
        new RecordingWorkflowOutputPort());
    WorkflowRunId id = WorkflowRunId.newId();

    // Act
    adapter.onNodeEvent(id, content("bugs", "no bu"));
    adapter.onNodeEvent(id, content("style", "ti"));
    adapter.onNodeEvent(id, content("bugs", "gs\nfound"));
    adapter.onNodeEvent(id, content("style", "dy\n"));
    adapter.onNodeEvent(id, content("bugs", "\n"));

    // Assert
    assertThat(stderr.toString(StandardCharsets.UTF_8).lines())
        .containsExactly("[bugs] no bugs", "[style] tidy", "[bugs] found");
  }

  @Test
  void onRunChanged_NodeOutOfVisits_NamesTheNodeThatKeptSendingItBack() {
    // Arrange
    ByteArrayOutputStream stderr = new ByteArrayOutputStream();
    ConsoleWorkflowOutputAdapter adapter = new ConsoleWorkflowOutputAdapter(
        TestTerminals.dumb().terminal(), new PrintStream(stderr, true, StandardCharsets.UTF_8),
        new RecordingWorkflowOutputPort());
    WorkflowDefinition definition = new WorkflowDefinition("flow", null, "spec", Map.of(
        "spec", agent(Map.of("done", List.of("review"))),
        "review", agent(Map.of("valid", List.of("end"), "invalid", List.of("spec")))));
    WorkflowRun run = new WorkflowRun(WorkflowRunId.newId(), definition, null, null,
        Path.of("/work"), "task", WorkflowRunStatus.FAILED, List.of("spec"), Map.of(
            "spec", new NodeState(NodeStatus.FAILED, 3, 0, null, null, "done", null, null,
                new NodeFailure(Reason.VISIT_LIMIT, "The node may be visited 3 times")),
            "review", new NodeState(NodeStatus.COMPLETED, 3, 0, null, "No REST contract",
                "invalid", null, null, null)),
        null, Instant.EPOCH, null);

    // Act
    adapter.onRunChanged(run, "spec");

    // Assert
    assertThat(stderr.toString(StandardCharsets.UTF_8).lines()).containsExactly(
        "✗ spec: узел исчерпал лимит посещений",
        "  spec выполнялся 3 раза, лимит maxVisits — 3.",
        "  Последним его вернул review с исходом invalid:",
        "    No REST contract",
        "  Ослабьте требования того, кто возвращает узел, поднимите maxVisits или продолжите "
            + "запуск: продолжение даёт узлу ещё столько же посещений.",
        "  Подробности: The node may be visited 3 times");
  }

  @Test
  void times_AgreesTheWordWithTheNumber() {
    // Act
    List<String> words = List.of(1, 2, 5, 12, 22).stream().map(VisitLoop::times).toList();

    // Assert
    assertThat(words).containsExactly("1 раз", "2 раза", "5 раз", "12 раз", "22 раза");
  }

  private static WorkflowNode agent(Map<String, List<String>> outcomes) {
    return new WorkflowNode(WorkflowNodeType.AGENT, "ollama", "qwen", false, List.of(), "do",
        outcomes, null, null, null);
  }

  private static NodeEvent content(String node, String text) {
    return new NodeEvent(node, 1, NodeEvent.Kind.CONTENT, text, null, null, null);
  }
}
