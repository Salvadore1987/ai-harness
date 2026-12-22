package dev.localllm.harness.adapter.claudecode;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import dev.localllm.harness.application.model.AgentEngineRequest;
import dev.localllm.harness.application.model.ChatCompletion;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.ChatRequest;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.TurnStatus;
import dev.localllm.harness.application.port.out.AgentEnginePort;
import dev.localllm.harness.application.port.out.ToolGateway;
import dev.localllm.harness.application.port.out.TurnOutputPort;

import static org.assertj.core.api.Assertions.assertThat;

class ClaudeCodeChatAdapterTest {

  @Test
  void cancelActive_TwoRequests_CancelsBoth() throws Exception {
    // Arrange
    BlockingEngine engine = new BlockingEngine();
    ClaudeCodeChatAdapter adapter = new ClaudeCodeChatAdapter(engine, Path.of("/work"));
    ChatRequest request = new ChatRequest(new ProviderId("claude-code"), "haiku",
        List.of(new ChatMessage(Role.USER, "Hi")), false);
    CompletableFuture<ChatCompletion> first =
        CompletableFuture.supplyAsync(() -> adapter.stream(request, chunk -> { }));
    CompletableFuture<ChatCompletion> second =
        CompletableFuture.supplyAsync(() -> adapter.stream(request, chunk -> { }));
    assertThat(engine.started.await(5, TimeUnit.SECONDS)).isTrue();

    // Act
    adapter.cancelActive();

    // Assert
    assertThat(first.get(5, TimeUnit.SECONDS).status()).isEqualTo(TurnStatus.CANCELLED);
    assertThat(second.get(5, TimeUnit.SECONDS).status()).isEqualTo(TurnStatus.CANCELLED);
  }

  /** Runs every turn until its session is cancelled. */
  private static final class BlockingEngine implements AgentEnginePort {

    private final CountDownLatch started = new CountDownLatch(2);
    private final Map<SessionId, CompletableFuture<ChatCompletion>> turns =
        new ConcurrentHashMap<>();

    @Override
    public ChatCompletion runTurn(AgentEngineRequest request, ToolGateway tools,
        TurnOutputPort output) {
      CompletableFuture<ChatCompletion> turn = new CompletableFuture<>();
      turns.put(request.sessionId(), turn);
      started.countDown();
      return turn.join();
    }

    @Override
    public void cancel(SessionId sessionId) {
      turns.get(sessionId).complete(ChatCompletion.cancelledBeforeStart());
    }

    @Override
    public void close(SessionId sessionId) {
      turns.remove(sessionId);
    }
  }
}
