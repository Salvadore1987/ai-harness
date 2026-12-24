package dev.localllm.harness.bootstrap;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import dev.localllm.harness.application.dto.command.DecideWorkflowNodeCommand;
import dev.localllm.harness.application.dto.command.ExecuteWorkflowRunCommand;
import dev.localllm.harness.application.dto.command.ProviderDraft;
import dev.localllm.harness.application.dto.command.SaveProviderCommand;
import dev.localllm.harness.application.dto.command.StartWorkflowRunCommand;
import dev.localllm.harness.application.dto.query.GetWorkflowRunCriteria;
import dev.localllm.harness.application.dto.result.WorkflowRunResult;
import dev.localllm.harness.application.dto.result.WorkflowRunSummaryResult;
import dev.localllm.harness.application.exception.WorkflowNodeFailedException;
import dev.localllm.harness.application.fixture.RecordingTurnOutputPort;
import dev.localllm.harness.application.fixture.WorkflowFixtures;
import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.NodeEvent;
import dev.localllm.harness.application.model.NodeResult;
import dev.localllm.harness.application.model.NodeVisit;
import dev.localllm.harness.application.model.PermissionMode;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.WorkflowDefinition;
import dev.localllm.harness.application.model.WorkflowName;
import dev.localllm.harness.application.model.WorkflowNode;
import dev.localllm.harness.application.model.WorkflowNodeType;
import dev.localllm.harness.application.model.WorkflowRunId;
import dev.localllm.harness.application.model.WorkflowRunStatus;
import dev.localllm.harness.application.port.in.DecideWorkflowNodeUseCase;
import dev.localllm.harness.application.port.in.ExecuteWorkflowRunUseCase;
import dev.localllm.harness.application.port.in.GetWorkflowRunQuery;
import dev.localllm.harness.application.port.in.SaveProviderUseCase;
import dev.localllm.harness.application.port.in.StartWorkflowRunUseCase;
import dev.localllm.harness.application.port.out.ProviderCatalogPort;
import dev.localllm.harness.application.port.out.SessionCatalogPort;
import dev.localllm.harness.application.port.out.WorkflowCatalogPort;
import dev.localllm.harness.application.service.NodeExecutor;
import dev.localllm.harness.application.service.TurnCancellation;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static com.github.tomakehurst.wiremock.stubbing.Scenario.STARTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * An agent node on a cloud provider in the whole application: the outcome is read from the
 * arguments of the model, and the session of the node is not stored.
 */
@SpringBootTest(
    classes = HarnessApplication.class,
    properties = {"harness.cli.enabled=false", "harness.home=build/test-workflow-home"})
class WorkflowNodeIT {

  private static final ProviderId CLAUDE_CODE = new ProviderId("claude-code");
  private static final String CHOSEN = "chosen";
  private static final WorkflowName FLOW = new WorkflowName("flow");
  private static final String MODEL = """
      {"type":"model","id":"claude-opus-5-5","display_name":"Claude Opus 5.5",
       "created_at":"2026-01-01T00:00:00Z","max_input_tokens":200000,"max_tokens":64000}""";

  @RegisterExtension
  static WireMockExtension claude = WireMockExtension.newInstance()
      .options(wireMockConfig().dynamicPort())
      .build();

  @TempDir
  private Path project;

  @Autowired
  private NodeExecutor executor;

  @Autowired
  private SessionCatalogPort sessions;

  @Autowired
  private ProviderCatalogPort providers;

  @Autowired
  private SaveProviderUseCase saveProvider;

  @Autowired
  private WorkflowCatalogPort files;

  @Autowired
  private StartWorkflowRunUseCase start;

  @Autowired
  private ExecuteWorkflowRunUseCase execute;

  @Autowired
  private DecideWorkflowNodeUseCase decide;

  @Autowired
  private GetWorkflowRunQuery read;

  @DynamicPropertySource
  static void claudeSettings(DynamicPropertyRegistry registry) {
    registry.add("harness.anthropic.base-url", claude::baseUrl);
    registry.add("harness.anthropic.api-key", () -> "test-key");
  }

  @Test
  void execute_CloudProviderWithTwoOutcomes_ReturnsTheChosenOneAndStoresNoSession() {
    // Arrange
    claude.stubFor(post("/v1/messages").inScenario("node").whenScenarioStateIs(STARTED)
        .willSetStateTo(CHOSEN).willReturn(answer("""
            {"type":"tool_use","id":"toolu_1","name":"workflow_outcome","input":{}}""", """
            {"type":"input_json_delta","partial_json":"{\\"outcome\\":\\"rework\\"}"}""",
            "tool_use")));
    claude.stubFor(post("/v1/messages").inScenario("node").whenScenarioStateIs(CHOSEN)
        .willReturn(answer("""
            {"type":"text","text":""}""", """
            {"type":"text_delta","text":"add multiplies"}""", "end_turn")));
    NodeVisit visit = new NodeVisit(SessionId.newId(), project,
        new WorkflowNode(WorkflowNodeType.AGENT, "anthropic", "claude-opus-5-5", false,
            List.of("read_file"), "Review {{input}}",
            Map.of("approved", List.of("end"), "rework", List.of("end")), null, null, null),
        null, Map.of("input", "Calc.java"));

    // Act
    NodeResult result = executor.execute(
        visit, new RecordingTurnOutputPort(), new TurnCancellation().forSingleTurn());

    // Assert
    assertThat(result.outcome()).isEqualTo("rework");
    assertThat(result.answer()).isEqualTo("add multiplies");
    assertThat(sessions.list(project)).isEmpty();
    claude.verify(postRequestedFor(urlEqualTo("/v1/messages"))
        .withRequestBody(matchingJsonPath("$.tools[1].name", equalTo("workflow_outcome")))
        .withRequestBody(matchingJsonPath("$.messages[0].content", containing("Review Calc.java")))
        .withRequestBody(matchingJsonPath("$.messages.length()", equalTo("1"))));
  }

  @Test
  @DisabledOnOs(OS.WINDOWS)
  void execute_AgentOnClaudeCode_GetsItsRoleItsSkillsAndTheSkillTool() throws Exception {
    // Arrange
    Path fake = Path.of(getClass().getResource("/fake-claude.sh").toURI());
    assertThat(fake.toFile().setExecutable(true)).isTrue();
    if (providers.find(CLAUDE_CODE).isEmpty()) {
      saveProvider.execute(new SaveProviderCommand(SaveProviderCommand.Mode.CREATE,
          new ProviderDraft(CLAUDE_CODE, "claude-code", null, null, "haiku", List.of(), Map.of(),
              null, Map.of("auth", "subscription", "executable", fake.toString()), null)));
    }
    Files.writeString(Files.createDirectories(project.resolve(".harness/skills/review"))
        .resolve("SKILL.md"), """
        ---
        name: review
        description: How to review
        ---
        Read the diff first.
        """);
    AgentDefinition agent = new AgentDefinition("reviewer", "Reviews", "claude-code", "haiku",
        false, List.of("review"), "You review code.", PermissionMode.PLAN, null, Map.of());
    NodeVisit visit = new NodeVisit(SessionId.newId(), project,
        WorkflowFixtures.agentNode("reviewer",
            Map.of("approved", List.of("end"), "rework", List.of("end"))), agent, Map.of());

    // Act: the fake never chooses an outcome
    assertThatThrownBy(() -> executor.execute(
        visit, new RecordingTurnOutputPort(), new TurnCancellation().forSingleTurn()))
        .isInstanceOf(WorkflowNodeFailedException.class);

    // Assert
    assertThat(Files.readString(project.resolve("system-prompt.txt")))
        .contains("You review code.", "Read the diff first.");
    assertThat(Files.readString(project.resolve("tools.json")))
        .contains("\"name\":\"skill\"", "\"name\":\"workflow_outcome\"",
            "\"name\":\"write_file\"")
        .doesNotContain("\"name\":\"save_answer\"");
  }

  @Test
  void run_AgentAndDecision_WaitsOnDiskAndEndsAfterTheDecision() {
    // Arrange
    claude.stubFor(post("/v1/messages").willReturn(answer("""
        {"type":"text","text":""}""", """
        {"type":"text_delta","text":"The plan"}""", "end_turn")));
    claude.stubFor(get(urlPathMatching("/v1/models.*")).willReturn(okJson(MODEL)));
    WorkflowNode plan = new WorkflowNode(WorkflowNodeType.AGENT, "anthropic", "claude-opus-5-5",
        false, List.of(), "Plan {{input}}", Map.of("done", List.of("approve")), null, null, null);
    WorkflowNode approve = new WorkflowNode(WorkflowNodeType.DECISION, null, null, false,
        List.of(), "Approve {{plan}}?", Map.of("approved", List.of("end")), null, null, null);
    files.find(FLOW, null).ifPresent(old -> files.delete(FLOW, null));
    files.save(FLOW, new WorkflowDefinition("flow", null, "plan",
        Map.of("plan", plan, "approve", approve)), null, null);

    // Act
    WorkflowRunId id =
        start.execute(new StartWorkflowRunCommand("flow", project, "a button")).runId();
    execute.execute(new ExecuteWorkflowRunCommand(id));
    WorkflowRunResult waiting = read.execute(new GetWorkflowRunCriteria(id));
    decide.execute(new DecideWorkflowNodeCommand(id, "approve", "approved", "go"));
    WorkflowRunSummaryResult done = execute.execute(new ExecuteWorkflowRunCommand(id));

    // Assert
    assertThat(waiting.run().status()).isEqualTo(WorkflowRunStatus.WAITING);
    assertThat(waiting.run().node("approve").question()).isEqualTo("Approve The plan?");
    assertThat(waiting.events()).extracting(NodeEvent::text).containsExactly("The plan");
    assertThat(done.status()).isEqualTo(WorkflowRunStatus.COMPLETED);
    assertThat(sessions.list(project)).isEmpty();
  }

  private static ResponseDefinitionBuilder answer(String block, String delta, String stop) {
    return aResponse().withHeader("Content-Type", "text/event-stream").withBody(
        event("message_start", """
            "message":{"id":"msg_1","type":"message","role":"assistant","model":"claude-opus-5-5",\
            "content":[],"stop_reason":null,"stop_sequence":null,\
            "usage":{"input_tokens":12,"output_tokens":1}}""")
        + event("content_block_start", "\"index\":0,\"content_block\":" + block)
        + event("content_block_delta", "\"index\":0,\"delta\":" + delta)
        + event("content_block_stop", "\"index\":0")
        + event("message_delta", "\"delta\":{\"stop_reason\":\"" + stop
            + "\",\"stop_sequence\":null},\"usage\":{\"output_tokens\":7}")
        + "event: message_stop\ndata: {\"type\":\"message_stop\"}\n\n");
  }

  private static String event(String type, String fields) {
    return "event: " + type + "\ndata: {\"type\":\"" + type + "\"," + fields + "}\n\n";
  }
}
