package dev.localllm.harness.bootstrap;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import dev.localllm.harness.application.fixture.RecordingTurnOutputPort;
import dev.localllm.harness.application.model.NodeResult;
import dev.localllm.harness.application.model.NodeVisit;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.WorkflowNode;
import dev.localllm.harness.application.model.WorkflowNodeType;
import dev.localllm.harness.application.port.out.SessionCatalogPort;
import dev.localllm.harness.application.service.NodeExecutor;
import dev.localllm.harness.application.service.TurnCancellation;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static com.github.tomakehurst.wiremock.stubbing.Scenario.STARTED;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * An agent node on a cloud provider in the whole application: the outcome is read from the
 * arguments of the model, and the session of the node is not stored.
 */
@SpringBootTest(
    classes = HarnessApplication.class,
    properties = {"harness.cli.enabled=false", "harness.home=build/test-workflow-home"})
class WorkflowNodeIT {

  private static final String CHOSEN = "chosen";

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
            Map.of("approved", List.of("end"), "rework", List.of("end")), null, null),
        Map.of("input", "Calc.java"));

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
