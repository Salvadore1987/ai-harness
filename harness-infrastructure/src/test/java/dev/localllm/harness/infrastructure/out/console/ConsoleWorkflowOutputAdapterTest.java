package dev.localllm.harness.infrastructure.out.console;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

import dev.localllm.harness.application.fixture.RecordingWorkflowOutputPort;
import dev.localllm.harness.application.model.NodeEvent;
import dev.localllm.harness.application.model.WorkflowRunId;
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

  private static NodeEvent content(String node, String text) {
    return new NodeEvent(node, 1, NodeEvent.Kind.CONTENT, text, null, null);
  }
}
