package dev.localllm.harness.infrastructure.in.rpc;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import dev.localllm.harness.application.dto.result.CompactionResult;
import dev.localllm.harness.application.dto.result.TurnResult;
import dev.localllm.harness.application.model.SubAgentCall;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.TurnStatus;
import dev.localllm.harness.application.port.out.TurnOutputPort;
import dev.localllm.harness.infrastructure.in.rpc.dto.TurnCompleteParams;

import static org.assertj.core.api.Assertions.assertThat;

class RpcTurnOutputAdapterTest {

  private static final String TURN = "0193a5b2-0000-7000-8000-000000000000";

  private final RpcTestContext context = new RpcTestContext();
  private final RpcTurnOutputAdapter adapter = context.turnOutput;

  @Test
  void onComplete_DuringTurn_IsHeldUntilEndWhileCompactionGoesOut() {
    // Arrange
    adapter.begin(TURN);
    adapter.onContent("ответ");

    // Act
    adapter.onComplete(new TurnResult("ответ", TurnStatus.COMPLETED, 5, 2, Duration.ofMillis(9)));
    adapter.onCompaction(new CompactionResult(true, true, 900, 300));
    TurnCompleteParams completion = adapter.end();

    // Assert
    assertThat(context.notifications()).extracting(message -> message.path("method").asString())
        .containsExactly("turn.content", "session.compacted");
    assertThat(completion).isEqualTo(new TurnCompleteParams(TURN, "completed", 5, 2, 9L));
    assertThat(adapter.end()).isNull();
  }

  @Test
  void subAgent_NestedAgent_MarksItsEventsAndLeavesThoseOfTheChat() {
    // Arrange
    context.connection.markInitialized("4.2");
    adapter.begin(TURN);
    TurnOutputPort lead = adapter.subAgent(new SubAgentCall("a1", null, "lead")).orElseThrow();
    TurnOutputPort coder = lead.subAgent(new SubAgentCall("b1", "a1", "coder")).orElseThrow();

    // Act
    adapter.onContent("чат");
    lead.onThinking("хм");
    coder.onAgentWaiting("writer");
    coder.onAgentWaiting(null);
    coder.onToolCall(new ToolCall("c1", "read_file", "{}"));
    coder.onToolResult(
        new ToolResult("c1", "read_file", "текст", false, false, Duration.ZERO));

    // Assert
    assertThat(context.notifications("turn.content")).singleElement().satisfies(content ->
        assertThat(content.propertyNames()).containsExactly("turnId", "text"));
    assertThat(context.notifications("turn.thinking")).singleElement().satisfies(thinking -> {
      assertThat(thinking.path("subagentId").asString()).isEqualTo("a1");
      assertThat(thinking.has("parentSubagentId")).isFalse();
      assertThat(thinking.path("agent").asString()).isEqualTo("lead");
    });
    assertThat(context.notifications("turn.agentWaiting")).satisfiesExactly(
        waiting -> assertThat(waiting.path("writer").asString()).isEqualTo("writer"),
        over -> assertThat(over.has("writer")).isFalse());
    assertThat(List.of(context.notifications("turn.toolCall").getFirst(),
        context.notifications("turn.toolResult").getFirst())).allSatisfy(event -> {
          assertThat(event.path("callId").asString()).isEqualTo("c1");
          assertThat(event.path("subagentId").asString()).isEqualTo("b1");
          assertThat(event.path("parentSubagentId").asString()).isEqualTo("a1");
          assertThat(event.path("agent").asString()).isEqualTo("coder");
        });
  }

  @ParameterizedTest
  @CsvSource({"4, false", "4.1, false", "4.2, true", "4.10, true"})
  void subAgent_VersionOfTheClient_ShowsTheWorkOnlyToOneThatKnowsAgents(
      String version, boolean shown) {
    // Arrange
    context.connection.markInitialized(version);
    adapter.begin(TURN);

    // Act & Assert: an older client could not tell it from the answer of the chat
    assertThat(adapter.subAgent(new SubAgentCall("a1", null, "reviewer")).isPresent())
        .isEqualTo(shown);
  }

  @Test
  void events_OutsideTurn_AreDropped() {
    // Act
    adapter.onThinking("хм");
    adapter.onContent("ответ");

    // Assert
    assertThat(context.notifications()).isEmpty();
  }
}
