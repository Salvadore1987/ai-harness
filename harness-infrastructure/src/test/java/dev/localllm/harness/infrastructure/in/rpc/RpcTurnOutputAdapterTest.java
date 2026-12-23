package dev.localllm.harness.infrastructure.in.rpc;

import java.time.Duration;

import org.junit.jupiter.api.Test;

import dev.localllm.harness.application.dto.result.CompactionResult;
import dev.localllm.harness.application.dto.result.TurnResult;
import dev.localllm.harness.application.model.SubAgentCall;
import dev.localllm.harness.application.model.TurnStatus;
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
  void subAgent_Desktop_DoesNotShowItsWork() {
    // Act & Assert: the client could not tell it from the answer of the chat
    assertThat(adapter.subAgent(new SubAgentCall("a1", null, "reviewer"))).isEmpty();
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
