package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.application.fixture.FakeAgentEnginePort;
import dev.localllm.harness.application.fixture.FakeInstructionsPort;
import dev.localllm.harness.application.fixture.FakeModelCatalogPort;
import dev.localllm.harness.application.fixture.FakeProviderCatalogPort;
import dev.localllm.harness.application.fixture.FakeSessionCatalogPort;
import dev.localllm.harness.application.fixture.FakeToolCallInspectorPort;
import dev.localllm.harness.application.fixture.FixedContextBudgetPort;
import dev.localllm.harness.application.fixture.InMemoryAgentCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryConversationPort;
import dev.localllm.harness.application.fixture.InMemoryKnowledgeCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryMemoryPort;
import dev.localllm.harness.application.fixture.InMemoryPermissionSettingsPort;
import dev.localllm.harness.application.fixture.InMemorySessionSettingsPort;
import dev.localllm.harness.application.fixture.InMemorySkillCatalogPort;
import dev.localllm.harness.application.fixture.InMemorySubAgentRecordPort;
import dev.localllm.harness.application.fixture.RecordingTurnOutputPort;
import dev.localllm.harness.application.mapper.AgentApplicationMapper;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.AgentMemory;
import dev.localllm.harness.application.model.AgentPolicy;
import dev.localllm.harness.application.model.ApprovalDecision;
import dev.localllm.harness.application.model.ApprovalRequest;
import dev.localllm.harness.application.model.ChatChunk;
import dev.localllm.harness.application.model.ChatCompletion;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.ChatRequest;
import dev.localllm.harness.application.model.ContextPolicy;
import dev.localllm.harness.application.model.PermissionMode;
import dev.localllm.harness.application.model.PromptMode;
import dev.localllm.harness.application.model.PromptPolicy;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.SubAgentCall;
import dev.localllm.harness.application.model.TokenUsage;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.ToolSource;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.model.ToolTurn;
import dev.localllm.harness.application.model.TurnStatus;
import dev.localllm.harness.application.port.out.ApprovalPort;
import dev.localllm.harness.application.port.out.ChatModelPort;
import dev.localllm.harness.application.port.out.ToolExecutorPort;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Agents that one turn calls at the same time, and those they call themselves. The id of a
 * call is also the task of its agent.
 */
@Timeout(value = 20, unit = TimeUnit.SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ParallelAgentsTest {

  private static final Path CWD = Path.of("/work/project");
  private static final String CHAT = "chat";
  private static final int RUNS = 20;

  private final SessionId sessionId = SessionId.newId();
  private final InMemoryAgentCatalogPort agents = new InMemoryAgentCatalogPort();
  private final ScriptedModel model = new ScriptedModel();
  private final RecordingTools tools = new RecordingTools();
  private final OneQuestionUser user = new OneQuestionUser();
  private final FakeToolCallInspectorPort inspector = new FakeToolCallInspectorPort();
  private final InMemoryPermissionSettingsPort settings = new InMemoryPermissionSettingsPort();
  private final InMemoryConversationPort conversation = new InMemoryConversationPort();
  private final RecordingTurnOutputPort output = new RecordingTurnOutputPort();
  private final TurnCancellation cancellation = new TurnCancellation();
  private final AgentParallelLimit limit = new AgentParallelLimit(4);
  private final TurnApplicationMapper turnMapper =
      Mappers.getMapper(TurnApplicationMapper.class);
  private final ContextMeter meter = new ContextMeter(
      new FixedContextBudgetPort(65_536), new ContextPolicy(0.8, 0.25, 4.0));
  private final SystemPromptBuilder prompt = new SystemPromptBuilder(new FakeInstructionsPort(),
      new InMemoryMemoryPort().catalog(), new InMemorySkillCatalogPort().catalog(),
      new InMemoryKnowledgeCatalogPort().catalog(), criteria -> List.of(),
      new PromptPolicy(8000, 4000, 4000, 4000));
  private final ToolCallGuard guard = new ToolCallGuard(tools, inspector, settings, user,
      cancellation, new RunSubAgentService(agents.tool(),
          new AgentTurns(inspector, settings, model, new FakeAgentEnginePort(),
              new FakeProviderCatalogPort(FakeProviderCatalogPort.OLLAMA), meter, prompt,
              new AgentPolicy(5, 2), Clock.systemUTC(), turnMapper),
          new FakeModelCatalogPort(FakeModelCatalogPort.QWEN), tools, inspector, user,
          new FakeAgentEnginePort(), output, cancellation, new InMemorySubAgentRecordPort(),
          Mappers.getMapper(AgentApplicationMapper.class), 3),
      agents.creator(), limit);

  @BeforeEach
  void setUp() {
    for (String name : List.of("coder", "tester", "reader")) {
      agents.save(new AgentDefinition(name, "Does " + name, "ollama",
          FakeModelCatalogPort.QWEN.name(), false, List.of(), "You are " + name + ".", null,
          null, Map.of()), null, null);
    }
  }

  @RepeatedTest(RUNS)
  void run_TwoAgents_WorkAtTheSameTimeAndAnswerInTheOrderOfTheCalls() {
    // Arrange
    CountDownLatch bothStarted = new CountDownLatch(2);
    CountDownLatch secondDone = new CountDownLatch(1);
    model.on("a", () -> {
      bothStarted.countDown();
      await(bothStarted);
      await(secondDone);
      return answer("first");
    });
    model.on("b", () -> {
      bothStarted.countDown();
      await(bothStarted);
      secondDone.countDown();
      return answer("second");
    });
    chatCalls(agent("a", "reader"), agent("b", "reader"));

    // Act
    run(PermissionMode.AUTO);

    // Assert
    assertThat(results()).extracting(ChatMessage::toolCallId).containsExactly("a", "b");
    assertThat(results().getFirst().content()).startsWith("first");
    assertThat(results().getLast().content()).startsWith("second");
  }

  @RepeatedTest(RUNS)
  void run_LimitOfOne_RunsTheAgentsOneByOneInTheOrderOfTheCalls() {
    // Arrange
    limit.set(1);
    for (String task : List.of("a", "b", "c")) {
      model.on(task, () -> answer(task));
    }
    chatCalls(agent("a", "coder"), agent("b", "tester"), agent("c", "reader"));

    // Act
    run(PermissionMode.AUTO);

    // Assert
    assertThat(output.toolResults()).extracting(ToolResult::callId)
        .containsExactly("a", "b", "c");
    assertThat(model.mostAtATime.get()).isEqualTo(1);
  }

  @Test
  void execute_CallsOfAnEngineInParallel_KeepTheLimit() throws Exception {
    // Arrange
    limit.set(2);
    ToolTurn turn = turn(PermissionMode.AUTO);
    ToolSpec tool = agents.tool().spec(CWD).orElseThrow();
    List<CompletableFuture<ToolResult>> results = new ArrayList<>();

    // Act
    try (ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor()) {
      for (int i = 0; i < 6; i++) {
        String task = "t" + i;
        model.on(task, () -> {
          pause();
          return answer(task);
        });
        results.add(CompletableFuture.supplyAsync(
            () -> guard.execute(turn, tool, agent(task, "reader")), threads));
      }
    }

    // Assert
    assertThat(results).allSatisfy(result -> assertThat(result.join().error()).isFalse());
    assertThat(model.mostAtATime.get()).isEqualTo(2);
  }

  @Test
  void run_LimitChangedDuringATurn_CountsFromTheNextOne() {
    // Arrange
    CountDownLatch both = new CountDownLatch(2);
    model.on("a", () -> {
      limit.set(1);
      return answer("a");
    });
    for (String task : List.of("b", "c")) {
      model.on(task, () -> {
        both.countDown();
        await(both);
        return answer(task);
      });
    }
    chatCalls(agent("a", "reader"));
    chatCalls(agent("b", "reader"), agent("c", "reader"));
    run(PermissionMode.AUTO);
    int before = model.mostAtATime.getAndSet(0);
    conversation.clear(sessionId);
    model.on("d", () -> answer("d"));
    model.on("e", () -> answer("e"));
    chatCalls(agent("d", "reader"), agent("e", "reader"));

    // Act
    run(PermissionMode.AUTO);

    // Assert
    assertThat(before).isEqualTo(2);
    assertThat(model.mostAtATime.get()).isEqualTo(1);
  }

  @Test
  void run_OneAgentFails_KeepsTheResultOfTheOther() {
    // Arrange
    model.on("a", () -> {
      throw new IllegalStateException("connection refused");
    });
    model.on("b", () -> answer("fine"));
    chatCalls(agent("a", "coder"), agent("b", "tester"));

    // Act
    run(PermissionMode.AUTO);

    // Assert
    assertThat(results().getFirst().content()).contains("connection refused");
    assertThat(results().getLast().content()).startsWith("fine");
  }

  @RepeatedTest(RUNS)
  void run_TwoWriters_ChangeFilesOneAfterTheOtherAndTheReaderDoesNotWait() {
    // Arrange
    CountDownLatch coderWrote = new CountDownLatch(1);
    CountDownLatch readerDone = new CountDownLatch(1);
    model.on("a", () -> calls(new ToolCall("a1", "write_file", "a1")));
    model.on("a", () -> {
      coderWrote.countDown();
      await(readerDone);
      awaitWait("coder");
      return calls(new ToolCall("a2", "write_file", "a2"));
    });
    model.on("a", () -> answer("done"));
    model.on("b", () -> {
      await(coderWrote);
      return calls(new ToolCall("b1", "run_command", "b1"));
    });
    model.on("b", () -> calls(new ToolCall("b2", "write_file", "b2")));
    model.on("b", () -> answer("done"));
    model.on("c", () -> {
      await(coderWrote);
      return calls(new ToolCall("c1", "read_file", "c1"));
    });
    model.on("c", () -> {
      readerDone.countDown();
      return answer("done");
    });
    chatCalls(agent("a", "coder"), agent("b", "tester"), agent("c", "reader"));

    // Act
    run(PermissionMode.AUTO);

    // Assert
    assertThat(tools.executed).filteredOn(id -> !id.startsWith("c"))
        .containsExactly("a1", "a2", "b1", "b2");
    RecordingTurnOutputPort tester = work("b", "tester");
    assertThat(tester.waits()).containsExactly("coder", "");
    assertThat(tester.toolResults().getFirst().output())
        .startsWith("[Before this call ran").contains("changed files: coder.")
        .endsWith("]\nran b1");
    assertThat(tester.toolResults().getLast().output()).isEqualTo("ran b2");
    assertThat(work("a", "coder").waits()).isEmpty();
    assertThat(work("c", "reader").waits()).isEmpty();
  }

  @RepeatedTest(RUNS)
  void run_WriterFails_PassesTheRightOn() {
    // Arrange
    CountDownLatch coderWrote = new CountDownLatch(1);
    model.on("a", () -> calls(new ToolCall("a1", "write_file", "a1")));
    model.on("a", () -> {
      coderWrote.countDown();
      awaitWait("coder");
      throw new IllegalStateException("gone");
    });
    model.on("b", () -> {
      await(coderWrote);
      return calls(new ToolCall("b1", "write_file", "b1"));
    });
    model.on("b", () -> answer("done"));
    chatCalls(agent("a", "coder"), agent("b", "tester"));

    // Act
    run(PermissionMode.AUTO);

    // Assert
    assertThat(tools.executed).containsExactly("a1", "b1");
    assertThat(results().getLast().content()).startsWith("done");
  }

  @RepeatedTest(RUNS)
  void run_CancelledWhileOthersWait_EndsEveryWait() {
    // Arrange
    limit.set(2);
    CountDownLatch coderWrote = new CountDownLatch(1);
    model.on("a", () -> calls(new ToolCall("a1", "write_file", "a1")));
    model.on("a", () -> {
      coderWrote.countDown();
      awaitWait("coder");
      cancellation.request();
      // The right is still taken: only the cancellation can end the wait.
      awaitWait("");
      return ChatCompletion.cancelledBeforeStart();
    });
    model.on("b", () -> {
      await(coderWrote);
      return calls(new ToolCall("b1", "write_file", "b1"));
    });
    // It may get the seat of the tester, which waits.
    model.on("c", () -> {
      awaitWait("");
      return ChatCompletion.cancelledBeforeStart();
    });
    chatCalls(agent("a", "coder"), agent("b", "tester"), agent("c", "reader"));

    // Act
    run(PermissionMode.AUTO);

    // Assert
    assertThat(tools.executed).containsExactly("a1");
    assertThat(results()).hasSize(3).allSatisfy(
        result -> assertThat(result.content()).startsWith("Cancelled by the user"));
    assertThat(output.results()).singleElement()
        .satisfies(result -> assertThat(result.status()).isEqualTo(TurnStatus.CANCELLED));
  }

  @RepeatedTest(RUNS)
  void run_ThreeLevelsWithOneSeat_ReachTheEnd() {
    // Arrange
    limit.set(1);
    // The other writer waits for the right of the lead, and the called agents need its seat.
    model.on("lead", () -> calls(new ToolCall("lead1", "write_file", "x")));
    model.on("lead", () -> calls(agent("mid", "tester"), agent("side", "reader")));
    model.on("lead", () -> answer("lead done"));
    model.on("mid", () -> calls(agent("leaf", "reader")));
    model.on("mid", () -> answer("mid done"));
    model.on("leaf", () -> calls(new ToolCall("leaf1", "write_file", "x")));
    model.on("leaf", () -> answer("leaf done"));
    model.on("side", () -> answer("side done"));
    model.on("other", () -> calls(new ToolCall("other1", "write_file", "x")));
    model.on("other", () -> answer("other done"));
    chatCalls(agent("lead", "coder"), agent("other", "tester"));

    // Act
    run(PermissionMode.AUTO);

    // Assert
    assertThat(results().getFirst().content()).startsWith("lead done");
    assertThat(results().getLast().content()).startsWith("other done");
    assertThat(tools.executed).containsExactly("lead1", "leaf1", "other1");
    assertThat(model.mostAtATime.get()).isEqualTo(1);
  }

  @RepeatedTest(RUNS)
  void run_CalledAgentsWrite_ShareTheRightOfTheirCallerOneByOne() {
    // Arrange
    CountDownLatch coderWrote = new CountDownLatch(1);
    model.on("a", () -> calls(new ToolCall("a1", "write_file", "x")));
    model.on("a", () -> {
      coderWrote.countDown();
      awaitWait("coder");
      return calls(agent("c", "reader"), agent("d", "reader"));
    });
    model.on("a", () -> answer("done"));
    for (String task : List.of("c", "d")) {
      model.on(task, () -> calls(new ToolCall(task + "1", "write_file", "x")));
      model.on(task, () -> calls(new ToolCall(task + "2", "write_file", "x")));
      model.on(task, () -> answer("done"));
    }
    model.on("b", () -> {
      await(coderWrote);
      return calls(new ToolCall("b1", "write_file", "x"));
    });
    model.on("b", () -> answer("done"));
    chatCalls(agent("a", "coder"), agent("b", "tester"));

    // Act
    run(PermissionMode.AUTO);

    // Assert
    assertThat(tools.executed).isIn(List.of("a1", "c1", "c2", "d1", "d2", "b1"),
        List.of("a1", "d1", "d2", "c1", "c2", "b1"));
  }

  @RepeatedTest(RUNS)
  void run_CancelledInACalledAgent_EndsTheWholeTree() {
    // Arrange
    limit.set(1);
    model.on("a", () -> calls(agent("mid", "tester"), agent("late", "reader")));
    model.on("mid", () -> calls(agent("leaf", "reader")));
    model.on("leaf", () -> {
      cancellation.request();
      return calls(new ToolCall("leaf1", "write_file", "x"));
    });
    chatCalls(agent("a", "coder"));

    // Act
    run(PermissionMode.AUTO);

    // Assert
    assertThat(tools.executed).isEmpty();
    assertThat(results()).singleElement().satisfies(
        result -> assertThat(result.content()).startsWith("Cancelled by the user"));
    assertThat(output.results()).singleElement()
        .satisfies(result -> assertThat(result.status()).isEqualTo(TurnStatus.CANCELLED));
  }

  @RepeatedTest(RUNS)
  void run_AgentsThatNeedConsent_AskOneQuestionAtATime() {
    // Arrange
    for (String task : List.of("a", "b", "c")) {
      model.on(task, () -> calls(new ToolCall(task + "1", "write_file", task)));
      model.on(task, () -> answer("done"));
    }
    chatCalls(agent("a", "coder"), agent("b", "tester"), agent("c", "reader"));

    // Act
    run(PermissionMode.MANUAL);

    // Assert
    assertThat(user.mostOpen.get()).isEqualTo(1);
    assertThat(tools.executed).containsExactlyInAnyOrder("a1", "b1", "c1");
    assertThat(tools.mostAtATime.get()).isEqualTo(1);
  }

  @Test
  void limit_OutOfRange_IsRejected() {
    // Act & Assert
    assertThatThrownBy(() -> new AgentParallelLimit(0))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> limit.set(17)).isInstanceOf(IllegalArgumentException.class);
    assertThat(limit.get()).isEqualTo(4);
  }

  private void chatCalls(ToolCall... calls) {
    model.on(CHAT, () -> calls(calls));
  }

  private void run(PermissionMode mode) {
    model.on(CHAT, () -> answer("done"));
    InMemorySessionSettingsPort switches = new InMemorySessionSettingsPort();
    List<ToolSpec> offered = new ArrayList<>(tools.available());
    offered.add(agents.tool().spec(CWD).orElseThrow());
    new ToolLoop(conversation,
        new SessionRegistrar(new FakeSessionCatalogPort(), switches, switches,
            Clock.systemUTC()),
        model, guard, output, new ConversationCompactor(conversation, model, meter), prompt,
        cancellation, new AgentPolicy(5, 2), turnMapper).run(turn(mode), offered);
  }

  private ToolTurn turn(PermissionMode mode) {
    return new ToolTurn(sessionId, CWD, ProviderId.OLLAMA, FakeModelCatalogPort.QWEN.name(),
        CHAT, false, true, true, "", true, PromptMode.AGENT, mode, null);
  }

  private List<ChatMessage> results() {
    return conversation.history(sessionId).stream()
        .filter(message -> message.role() == Role.TOOL_RESULT).toList();
  }

  private RecordingTurnOutputPort work(String task, String agent) {
    return output.subAgents().get(new SubAgentCall(task, null, agent));
  }

  /** Waits until the last thing the agent of {@code b} told about its waits is the given one. */
  private void awaitWait(String writer) {
    while (true) {
      RecordingTurnOutputPort tester = work("b", "tester");
      if (tester != null && !tester.waits().isEmpty()
          && tester.waits().getLast().equals(writer)) {
        return;
      }
      pause();
    }
  }

  private static ToolCall agent(String task, String name) {
    return new ToolCall(task, "agent_run", name + ": " + task);
  }

  private static ChatCompletion answer(String text) {
    return completion(text);
  }

  private static ChatCompletion calls(ToolCall... calls) {
    return completion("", calls);
  }

  private static ChatCompletion completion(String text, ToolCall... calls) {
    return new ChatCompletion(text, TurnStatus.COMPLETED, new TokenUsage(1, 1), Duration.ZERO,
        List.of(calls), null, null);
  }

  private static void await(CountDownLatch latch) {
    try {
      assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
    } catch (InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }

  private static void pause() {
    try {
      TimeUnit.MILLISECONDS.sleep(2);
    } catch (InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }

  /** Answers every session from a script of its own, chosen by its first user message. */
  private static final class ScriptedModel implements ChatModelPort {

    private final Map<String, Deque<Supplier<ChatCompletion>>> scripts =
        new ConcurrentHashMap<>();
    private final AtomicInteger agentsAtWork = new AtomicInteger();
    private final AtomicInteger mostAtATime = new AtomicInteger();

    private void on(String task, Supplier<ChatCompletion> step) {
      scripts.computeIfAbsent(task, key -> new ArrayDeque<>()).add(step);
    }

    @Override
    public ChatCompletion stream(ChatRequest request, Consumer<ChatChunk> chunkConsumer) {
      String task = request.messages().stream()
          .filter(message -> message.role() == Role.USER).findFirst().orElseThrow().content();
      Supplier<ChatCompletion> step = scripts.get(task).remove();
      if (CHAT.equals(task)) {
        return step.get();
      }
      mostAtATime.accumulateAndGet(agentsAtWork.incrementAndGet(), Math::max);
      try {
        return step.get();
      } finally {
        agentsAtWork.decrementAndGet();
      }
    }

    @Override
    public void cancelActive() {
      // The steps look at the cancellation themselves.
    }
  }

  /** Records the ids of the executed calls and how many ran at a time. */
  private static final class RecordingTools implements ToolExecutorPort {

    private final List<String> executed = new CopyOnWriteArrayList<>();
    private final AtomicInteger running = new AtomicInteger();
    private final AtomicInteger mostAtATime = new AtomicInteger();

    @Override
    public List<ToolSpec> available() {
      return List.of("read_file", "write_file", "run_command").stream()
          .map(name -> new ToolSpec(name, name, "{}", ToolSource.BUILTIN, null)).toList();
    }

    @Override
    public ToolResult execute(ToolCall call, SessionId session, Path workingDirectory,
        @Nullable AgentMemory memory) {
      mostAtATime.accumulateAndGet(running.incrementAndGet(), Math::max);
      pause();
      executed.add(call.id());
      running.decrementAndGet();
      return new ToolResult(
          call.id(), call.name(), "ran " + call.id(), false, false, Duration.ZERO);
    }
  }

  /** Allows everything after a moment and counts the questions open at the same time. */
  private static final class OneQuestionUser implements ApprovalPort {

    private final AtomicInteger open = new AtomicInteger();
    private final AtomicInteger mostOpen = new AtomicInteger();

    @Override
    public CompletableFuture<ApprovalDecision> request(ApprovalRequest request) {
      mostOpen.accumulateAndGet(open.incrementAndGet(), Math::max);
      return CompletableFuture.supplyAsync(() -> {
        pause();
        open.decrementAndGet();
        return ApprovalDecision.allow();
      });
    }
  }
}
