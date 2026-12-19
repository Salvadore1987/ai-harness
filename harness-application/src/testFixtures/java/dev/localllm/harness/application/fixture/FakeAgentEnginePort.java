package dev.localllm.harness.application.fixture;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.AgentEngineRequest;
import dev.localllm.harness.application.model.ChatCompletion;
import dev.localllm.harness.application.model.CompactionOutcome;
import dev.localllm.harness.application.model.EngineUsage;
import dev.localllm.harness.application.model.ProviderState;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.TokenUsage;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.model.TurnStatus;
import dev.localllm.harness.application.port.out.AgentEnginePort;
import dev.localllm.harness.application.port.out.ToolGateway;
import dev.localllm.harness.application.port.out.TurnOutputPort;

/**
 * Scripted agent engine: calls the queued tools through the gateway, streams the thinking and
 * the answer, and records every request, the offered tools and the tool results.
 */
public final class FakeAgentEnginePort implements AgentEnginePort {

  private final List<AgentEngineRequest> requests = new ArrayList<>();
  private final List<List<ToolSpec>> offeredTools = new ArrayList<>();
  private final List<ToolCall> calls = new ArrayList<>();
  private final List<ToolResult> results = new ArrayList<>();
  private final List<SessionId> cancelled = new ArrayList<>();
  private final List<SessionId> closed = new ArrayList<>();
  private final List<AgentEngineRequest> compactions = new ArrayList<>();
  private final Map<SessionId, EngineUsage> usages = new HashMap<>();
  private CompactionOutcome compaction = new CompactionOutcome(false, false, 0, 0);
  private String answer = "";
  private String thinking = "";
  private TurnStatus status = TurnStatus.COMPLETED;
  private TokenUsage usage = new TokenUsage(120, 34);
  private @Nullable ProviderState engineState;
  private @Nullable RuntimeException failure;
  private boolean cancelDuringCalls;
  private Runnable cancelAction = () -> { };

  /**
   * Queues tool calls the engine makes before it answers.
   *
   * @param scripted calls in order
   * @return this fake
   */
  public FakeAgentEnginePort thenCall(ToolCall... scripted) {
    calls.addAll(List.of(scripted));
    return this;
  }

  /**
   * Sets the answer of the turn.
   *
   * @param text answer text
   * @param state engine state returned with the answer, {@code null} for none
   * @return this fake
   */
  public FakeAgentEnginePort answer(String text, @Nullable ProviderState state) {
    answer = text;
    engineState = state;
    return this;
  }

  /**
   * Streams reasoning before the answer.
   *
   * @param text reasoning text
   * @return this fake
   */
  public FakeAgentEnginePort thinking(String text) {
    thinking = text;
    return this;
  }

  /**
   * Ends the turns with a status.
   *
   * @param turnStatus status of the turn
   * @return this fake
   */
  public FakeAgentEnginePort status(TurnStatus turnStatus) {
    status = turnStatus;
    return this;
  }

  /**
   * Fails the next turns before anything is streamed.
   *
   * @param error failure to throw
   * @return this fake
   */
  public FakeAgentEnginePort failWith(RuntimeException error) {
    failure = error;
    return this;
  }

  /**
   * Cancels the turn of the session through {@code cancel} before the queued calls are made.
   *
   * @param service cancels the turn as the user would
   * @return this fake
   */
  public FakeAgentEnginePort cancelBeforeCalls(Runnable service) {
    cancelDuringCalls = true;
    cancelAction = service;
    return this;
  }

  @Override
  public ChatCompletion runTurn(AgentEngineRequest request, ToolGateway tools,
      TurnOutputPort output) {
    requests.add(request);
    offeredTools.add(tools.tools());
    if (failure != null) {
      throw failure;
    }
    if (cancelDuringCalls) {
      cancelAction.run();
    }
    for (ToolCall call : calls) {
      results.add(tools.call(call));
    }
    if (!thinking.isEmpty()) {
      output.onThinking(thinking);
    }
    output.onContent(answer);
    return new ChatCompletion(answer, status, usage, Duration.ofMillis(5), List.of(), null,
        engineState);
  }

  /**
   * Sets the outcome of the next compactions.
   *
   * @param outcome outcome to return
   * @return this fake
   */
  public FakeAgentEnginePort compactWith(CompactionOutcome outcome) {
    compaction = outcome;
    return this;
  }

  /**
   * Reports the usage of a session, as after a turn.
   *
   * @param sessionId the session
   * @param usage what the engine reports
   * @return this fake
   */
  public FakeAgentEnginePort reportUsage(SessionId sessionId, EngineUsage usage) {
    usages.put(sessionId, usage);
    return this;
  }

  /**
   * Compactions the engine was asked for.
   *
   * @return requests in order
   */
  public List<AgentEngineRequest> compactions() {
    return List.copyOf(compactions);
  }

  @Override
  public CompactionOutcome compact(AgentEngineRequest request) {
    compactions.add(request);
    return compaction;
  }

  @Override
  public Optional<EngineUsage> usage(SessionId sessionId) {
    return Optional.ofNullable(usages.get(sessionId));
  }

  @Override
  public void cancel(SessionId sessionId) {
    cancelled.add(sessionId);
  }

  @Override
  public void close(SessionId sessionId) {
    closed.add(sessionId);
  }

  /**
   * Requests the engine received.
   *
   * @return requests in order
   */
  public List<AgentEngineRequest> requests() {
    return List.copyOf(requests);
  }

  /**
   * Tools the gateway offered in every turn.
   *
   * @return tool lists in turn order
   */
  public List<List<ToolSpec>> offeredTools() {
    return List.copyOf(offeredTools);
  }

  /**
   * Results the gateway returned for the queued calls.
   *
   * @return results in order
   */
  public List<ToolResult> results() {
    return List.copyOf(results);
  }

  /**
   * Sessions whose turn was cancelled.
   *
   * @return sessions in order
   */
  public List<SessionId> cancelled() {
    return List.copyOf(cancelled);
  }

  /**
   * Sessions that were closed.
   *
   * @return sessions in order
   */
  public List<SessionId> closed() {
    return List.copyOf(closed);
  }
}
