package dev.localllm.harness.application.service;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.localllm.harness.application.fixture.InMemoryWorkflowRunPort;
import dev.localllm.harness.application.fixture.RecordingWorkflowOutputPort;
import dev.localllm.harness.application.model.NodeEvent;
import dev.localllm.harness.application.model.NodeEvent.Kind;
import dev.localllm.harness.application.model.SubAgentCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.WorkflowRunId;
import dev.localllm.harness.application.port.out.TurnOutputPort;

import static org.assertj.core.api.Assertions.assertThat;

class NodeFeedTest {

  private final WorkflowRunId id = WorkflowRunId.newId();
  private final InMemoryWorkflowRunPort runs = new InMemoryWorkflowRunPort();

  @Test
  void subAgent_TwoAgentsWriteAtTheSameTime_StoresTheirTextsApart() {
    // Arrange
    SubAgentCall first = new SubAgentCall("s1", null, "coder");
    SubAgentCall second = new SubAgentCall("s2", null, "tester");
    ToolResult failed = new ToolResult("s1", "agent_run", "failed", true, false, Duration.ZERO);

    // Act
    try (NodeFeed feed = new NodeFeed(id, "a", 1, runs, new RecordingWorkflowOutputPort())) {
      TurnOutputPort coder = feed.subAgent(first).orElseThrow();
      TurnOutputPort tester = feed.subAgent(second).orElseThrow();
      coder.onContent("One ");
      tester.onContent("Two ");
      coder.onContent("half");
      tester.onContent("parts");
      feed.onToolResult(failed);
    }

    // Assert
    assertThat(runs.events(id)).isEqualTo(List.of(
        new NodeEvent("a", 1, Kind.CONTENT, "One half", null, null, null, first),
        new NodeEvent("a", 1, Kind.TOOL_RESULT, null, null, failed, null, null),
        new NodeEvent("a", 1, Kind.CONTENT, "Two parts", null, null, null, second)));
  }

  @Test
  void onAgentWaiting_CalledAgent_IsShownAndNotStored() {
    // Arrange
    SubAgentCall call = new SubAgentCall("s1", null, "coder");
    RecordingWorkflowOutputPort output = new RecordingWorkflowOutputPort();

    // Act
    try (NodeFeed feed = new NodeFeed(id, "a", 1, runs, output)) {
      feed.subAgent(call).orElseThrow().onAgentWaiting("tester");
    }

    // Assert
    assertThat(output.events()).containsExactly(
        new NodeEvent("a", 1, Kind.AGENT_WAITING, "tester", null, null, null, call));
    assertThat(runs.events(id)).isEmpty();
  }
}
