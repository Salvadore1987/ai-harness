package dev.localllm.harness.infrastructure.in.rpc;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.locks.LockSupport;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

import dev.localllm.harness.application.fixture.WorkflowFixtures;
import dev.localllm.harness.application.model.ChatChunk;
import dev.localllm.harness.application.model.NodeEvent;
import dev.localllm.harness.application.model.SubAgentCall;
import dev.localllm.harness.application.model.WorkflowRunId;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code workflow.*} methods over the real application services and in-memory ports.
 */
class RpcWorkflowMethodsTest {

  private static final String FEATURE = "{\"name\":\"feature\",\"start\":\"plan\",\"nodes\":{"
      + "\"plan\":{\"type\":\"agent\",\"provider\":\"ollama\",\"model\":\"qwen3.5:27b\","
      + "\"prompt\":\"Plan {{input}}\",\"outcomes\":{\"done\":[\"approve\"]},"
      + "\"position\":{\"x\":10,\"y\":20}},"
      + "\"approve\":{\"type\":\"decision\",\"prompt\":\"Approve {{plan}}?\","
      + "\"outcomes\":{\"yes\":[\"end\"],\"no\":[\"plan\"]}}}}";

  @TempDir
  Path project;

  private final RpcTestContext context = new RpcTestContext().initialized();

  @Test
  void saveListGetValidateDelete_Workflow_KeepTheShapeOfTheFile() {
    // Act
    JsonNode saved = context.result("workflow.save", "{\"cwd\":" + context.json(project)
        + ",\"scope\":\"project\",\"definition\":" + FEATURE + "}");
    JsonNode listed = context.result("workflow.list", cwd());
    JsonNode got = context.result("workflow.get", "{\"cwd\":" + context.json(project)
        + ",\"name\":\"feature\",\"scope\":\"project\"}");
    JsonNode problems = context.result("workflow.validate", "{\"definition\":"
        + FEATURE.replace("[\"end\"]", "[\"nowhere\"]") + "}");
    JsonNode conflict = context.error("workflow.save", "{\"cwd\":" + context.json(project)
        + ",\"scope\":\"project\",\"definition\":" + FEATURE + ",\"revision\":\"stale\"}");
    JsonNode deleted = context.result("workflow.delete", "{\"cwd\":" + context.json(project)
        + ",\"name\":\"feature\",\"scope\":\"project\"}");

    // Assert
    assertThat(saved.path("revision").asString()).isNotBlank();
    assertThat(saved.path("problems")).isEmpty();
    assertThat(listed.path("workflows")).singleElement().satisfies(workflow -> {
      assertThat(workflow.path("name").asString()).isEqualTo("feature");
      assertThat(workflow.path("scope").asString()).isEqualTo("project");
      assertThat(workflow.path("problems").asInt()).isZero();
    });
    assertThat(got.path("revision").asString()).isEqualTo(saved.path("revision").asString());
    JsonNode nodes = got.path("definition").path("nodes");
    assertThat(nodes.propertyNames()).containsExactly("plan", "approve");
    assertThat(nodes.path("plan").path("type").asString()).isEqualTo("agent");
    assertThat(nodes.path("plan").path("position").path("y").asDouble()).isEqualTo(20.0);
    assertThat(nodes.path("approve").path("outcomes").path("no").get(0).asString())
        .isEqualTo("plan");
    assertThat(problems.path("problems")).anySatisfy(problem -> {
      assertThat(problem.path("kind").asString()).isEqualTo("unknown_target");
      assertThat(problem.path("node").asString()).isEqualTo("approve");
      assertThat(problem.path("message").asString())
          .isEqualTo("исход ведёт к несуществующему узлу (nowhere)");
    });
    assertThat(conflict.path("code").asInt()).isEqualTo(200_017);
    assertThat(deleted.path("deleted").asBoolean()).isTrue();
  }

  @Test
  void saveAndGet_NodeWithAnAgent_KeepsTheAgent() {
    // Act
    context.result("workflow.save", "{\"cwd\":" + context.json(project)
        + ",\"scope\":\"project\",\"definition\":{\"name\":\"feature\",\"start\":\"a\","
        + "\"nodes\":{\"a\":{\"type\":\"agent\",\"agent\":\"reviewer\",\"prompt\":\"x\","
        + "\"outcomes\":{\"done\":[\"end\"]}}}}}");
    JsonNode got = context.result("workflow.get", "{\"cwd\":" + context.json(project)
        + ",\"name\":\"feature\",\"scope\":\"project\"}");

    // Assert
    assertThat(got.path("definition").path("nodes").path("a").path("agent").asString())
        .isEqualTo("reviewer");
    assertThat(got.path("problems")).singleElement().satisfies(problem ->
        assertThat(problem.path("kind").asString()).isEqualTo("unknown_agent"));
  }

  @Test
  void run_StartDecideAndChatWhileWaiting_ReportsTheRunAndFreesTheChat() {
    // Arrange
    save();
    context.chatModel.respondWith(new ChatChunk.Content("plan v1"));

    // Act
    String runId = context.result("workflow.run.start", "{\"cwd\":" + context.json(project)
        + ",\"name\":\"feature\",\"input\":\"a button\"}").path("runId").asString();
    awaitStatus("waiting");
    context.result("session.start", cwd());
    context.result("turn.send", "{\"text\":\"привет\"}");
    context.await("turn.complete");
    JsonNode decided = context.result("workflow.run.decide", "{\"runId\":\"" + runId
        + "\",\"nodeId\":\"approve\",\"outcome\":\"yes\",\"comment\":\"ok\"}");
    JsonNode completed = awaitStatus("completed");
    JsonNode got = context.result("workflow.run.get", "{\"runId\":\"" + runId + "\"}");
    JsonNode listed = context.result("workflow.run.list", cwd());
    JsonNode deleted = context.result("workflow.run.delete", "{\"runId\":\"" + runId + "\"}");

    // Assert
    assertThat(decided.path("runId").asString()).isEqualTo(runId);
    List<JsonNode> changes = context.notifications("workflow.run.changed");
    assertThat(changes).extracting(change -> change.path("status").asString())
        .containsSubsequence("running", "waiting", "completed");
    assertThat(changes).allSatisfy(change ->
        assertThat(change.path("runId").asString()).isEqualTo(runId));
    JsonNode waiting = changes.stream()
        .filter(change -> "waiting".equals(change.path("status").asString())).findFirst()
        .orElseThrow();
    assertThat(waiting.path("active").get(0).asString()).isEqualTo("approve");
    assertThat(waiting.path("nodes").path("approve").path("question").asString())
        .isEqualTo("Approve plan v1?");
    assertThat(context.notifications("workflow.run.event")).anySatisfy(event -> {
      assertThat(event.path("nodeId").asString()).isEqualTo("plan");
      assertThat(event.path("kind").asString()).isEqualTo("content");
      assertThat(event.path("visit").asInt()).isEqualTo(1);
    });
    assertThat(completed.path("result").asString()).isEqualTo("ok");
    JsonNode run = got.path("run");
    assertThat(run.path("status").asString()).isEqualTo("completed");
    assertThat(run.path("cwd").asString()).isEqualTo(project.toString());
    assertThat(run.path("scope").asString()).isEqualTo("project");
    assertThat(run.path("revision").asString()).isNotEmpty();
    assertThat(run.path("nodes").path("plan").path("answer").asString()).isEqualTo("plan v1");
    assertThat(run.path("nodes").path("approve").path("answer").asString()).isEqualTo("ok");
    assertThat(run.path("definition").path("nodes").propertyNames())
        .containsExactly("plan", "approve");
    assertThat(got.path("events")).singleElement().satisfies(event ->
        assertThat(event.path("text").asString()).isEqualTo("plan v1"));
    assertThat(listed.path("runs")).singleElement().satisfies(summary ->
        assertThat(summary.path("status").asString()).isEqualTo("completed"));
    assertThat(deleted.path("deleted").asBoolean()).isTrue();
  }

  @Test
  void runEvents_OfACalledAgent_AreMarkedAndHiddenFromAnOlderClient() {
    // Arrange
    context.agents.save(WorkflowFixtures.agentDefinition("reviewer", null), project, null);
    context.result("workflow.save", "{\"cwd\":" + context.json(project)
        + ",\"scope\":\"project\",\"definition\":{\"name\":\"feature\",\"start\":\"a\","
        + "\"nodes\":{\"a\":{\"type\":\"agent\",\"agent\":\"reviewer\","
        + "\"prompt\":\"{{input}}\",\"outcomes\":{\"done\":[\"end\"]}}}}}");
    context.chatModel.respondWith(new ChatChunk.Content("ok"));
    String runId = context.result("workflow.run.start", "{\"cwd\":" + context.json(project)
        + ",\"name\":\"feature\",\"input\":\"x\"}").path("runId").asString();
    awaitStatus("completed");
    WorkflowRunId id = new WorkflowRunId(UUID.fromString(runId));
    SubAgentCall call = new SubAgentCall("s1", null, "coder");
    NodeEvent content =
        new NodeEvent("a", 1, NodeEvent.Kind.CONTENT, "код", null, null, null, call);
    context.workflowRuns.append(id, content);

    // Act
    context.workflowOutput.onNodeEvent(id,
        new NodeEvent("a", 1, NodeEvent.Kind.AGENT_WAITING, "tester", null, null, null, call));
    JsonNode got = context.result("workflow.run.get", "{\"runId\":\"" + runId + "\"}");
    int sent = context.notifications("workflow.run.event").size();
    context.connection.markInitialized("4.1");
    context.workflowOutput.onNodeEvent(id, content);
    JsonNode older = context.result("workflow.run.get", "{\"runId\":\"" + runId + "\"}");

    // Assert
    assertThat(got.path("run").path("agents").path("reviewer").asString()).isEqualTo("r1");
    assertThat(context.notifications("workflow.run.event")).hasSize(sent);
    JsonNode waiting = context.notifications("workflow.run.event").getLast();
    assertThat(waiting.path("kind").asString()).isEqualTo("agentWaiting");
    assertThat(waiting.path("writer").asString()).isEqualTo("tester");
    assertThat(waiting.has("text")).isFalse();
    assertThat(waiting.path("subagentId").asString()).isEqualTo("s1");
    assertThat(waiting.path("agent").asString()).isEqualTo("coder");
    assertThat(got.path("events")).hasSize(2);
    assertThat(got.path("events").get(1).path("subagentId").asString()).isEqualTo("s1");
    assertThat(older.path("events")).hasSize(1);
  }

  @Test
  void listCancelAndResume_WaitingRunReloaded_ListedUnfinishedThenAsksAgain() {
    // Arrange
    save();
    context.chatModel.respondWith(new ChatChunk.Content("plan v1"));
    String runId = context.result("workflow.run.start", "{\"cwd\":" + context.json(project)
        + ",\"name\":\"feature\",\"input\":\"a button\"}").path("runId").asString();
    awaitStatus("waiting");

    // Act
    JsonNode waiting = context.result("workflow.run.list", cwd()).path("runs").get(0);
    JsonNode cancelled = context.result("workflow.run.cancel", "{\"runId\":\"" + runId + "\"}");
    String stopped = context.result("workflow.run.get", "{\"runId\":\"" + runId + "\"}")
        .path("run").path("status").asString();
    JsonNode resumed = context.result("workflow.run.resume",
        "{\"runId\":\"" + runId + "\",\"reload\":true}");

    // Assert
    assertThat(waiting.path("status").asString()).isEqualTo("waiting");
    assertThat(waiting.has("finishedAt")).isFalse();
    assertThat(cancelled.path("cancelled").asBoolean()).isTrue();
    assertThat(stopped).isEqualTo("cancelled");
    assertThat(resumed.path("runId").asString()).isEqualTo(runId);
    awaitStatus("waiting", 2);
  }

  @Test
  void turnAndRun_EachRefusesTheOther() {
    // Arrange
    save();
    context.result("session.start", cwd());

    // Act
    context.connection.beginRun("workflow.run.start");
    JsonNode turnRefused = context.error("turn.send", "{\"text\":\"привет\"}");
    context.connection.endRun();
    context.connection.beginTurn("turn");
    JsonNode runRefused = context.error("workflow.run.start", "{\"cwd\":"
        + context.json(project) + ",\"name\":\"feature\",\"input\":\"a button\"}");
    context.connection.endTurn();

    // Assert
    assertThat(turnRefused.path("code").asInt()).isEqualTo(200_019);
    assertThat(turnRefused.path("message").asString()).startsWith("Выполняется workflow");
    assertThat(runRefused.path("code").asInt()).isEqualTo(200_002);
    assertThat(context.workflowRuns.list()).isEmpty();
  }

  @Test
  void runMethods_BadIdOrUnknownWorkflow_AreRefused() {
    // Act
    JsonNode badId = context.error("workflow.run.get", "{\"runId\":\"x\"}");
    JsonNode unknown = context.error("workflow.run.start", "{\"cwd\":" + context.json(project)
        + ",\"name\":\"absent\",\"input\":\"a\"}");
    JsonNode badType = context.error("workflow.validate", "{\"definition\":"
        + FEATURE.replace("\"decision\"", "\"oracle\"") + "}");

    // Assert
    assertThat(badId.path("code").asInt()).isEqualTo(RpcProtocol.INVALID_PARAMS);
    assertThat(unknown.path("code").asInt()).isEqualTo(300_015);
    assertThat(badType.path("code").asInt()).isEqualTo(RpcProtocol.INVALID_PARAMS);
  }

  private void save() {
    context.result("workflow.save", "{\"cwd\":" + context.json(project)
        + ",\"scope\":\"project\",\"definition\":" + FEATURE + "}");
  }

  private String cwd() {
    return "{\"cwd\":" + context.json(project) + "}";
  }

  private JsonNode awaitStatus(String status) {
    return awaitStatus(status, 1);
  }

  /** Waits for the given number of {@code workflow.run.changed} with the status. */
  private JsonNode awaitStatus(String status, int count) {
    long deadline = System.nanoTime() + 5_000_000_000L;
    while (System.nanoTime() < deadline) {
      List<JsonNode> found = context.notifications("workflow.run.changed").stream()
          .filter(change -> status.equals(change.path("status").asString())).toList();
      if (found.size() >= count) {
        return found.get(count - 1);
      }
      LockSupport.parkNanos(10_000_000L);
    }
    throw new AssertionError("No " + status + " in " + context.notifications());
  }
}
