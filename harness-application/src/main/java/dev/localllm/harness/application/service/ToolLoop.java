package dev.localllm.harness.application.service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.dto.result.TurnResult;
import dev.localllm.harness.application.exception.AgentLimitExceededException;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.AgentPolicy;
import dev.localllm.harness.application.model.ChatChunk;
import dev.localllm.harness.application.model.ChatCompletion;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.ChatRequest;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.TokenUsage;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.model.ToolTurn;
import dev.localllm.harness.application.model.TurnStatus;
import dev.localllm.harness.application.port.out.ChatModelPort;
import dev.localllm.harness.application.port.out.ConversationPort;
import dev.localllm.harness.application.port.out.TurnOutputPort;

/**
 * Runs a turn with tool calls: asks the model, executes the tool calls it requests, returns the
 * results and repeats until the model answers without a call.
 *
 * <p>{@code agent} turns run with all tools, {@code chat} turns with the context tools only
 * ({@link TurnTools}); the mode also selects the system prompt.
 *
 * <p>Every step is stored right away: the assistant message with its calls, then one result
 * message per call, so a resumed session always has a result for each call. The loop stops at
 * {@link AgentPolicy#maxIterations()} model requests or after
 * {@link AgentPolicy#maxParseFailures()} consecutive steps that called only unknown tools or
 * wrote a tool call that could not be read; such a call is stored as
 * {@link ToolCall#PARSE_ERROR} and answered with {@code TOOL_ERROR}.
 * Calls of {@code agent_run} next to each other run at the same time, the others one by one.
 * Cancellation stops the running stream at once and the loop before the next tool call; calls
 * that were skipped get a "cancelled" result. The system prompt is not stored:
 * {@link SystemPromptBuilder} rebuilds it on every request, and it stays the same between turns
 * while the rules do not change, so the prompt prefix can be reused by the model server.
 */
public class ToolLoop {

  private static final String CANCELLED_OUTPUT = "Cancelled by the user before execution";
  private static final String TOOL_ERROR_PREFIX = "TOOL_ERROR: ";
  private static final String TOOL_ERROR_SUFFIX = ". Repeat the call in the correct format.";

  private static final String PLAN_REMINDER = "\n\n[Plan mode: until a plan is approved, hand it "
      + "in by calling present_plan, not as text.]";

  private final ConversationPort conversationPort;
  private final SessionRegistrar sessionRegistrar;
  private final ChatModelPort chatModelPort;
  private final ToolCallGuard toolCallGuard;
  private final TurnOutputPort turnOutputPort;
  private final ConversationCompactor compactor;
  private final SystemPromptBuilder systemPromptBuilder;
  private final TurnCancellation cancellation;
  private final AgentPolicy policy;
  private final TurnApplicationMapper mapper;

  /**
   * Creates the loop.
   *
   * @param conversationPort conversation history storage
   * @param sessionRegistrar stores the session metadata on the first turn
   * @param chatModelPort language model
   * @param toolCallGuard runs the tool calls the user allows
   * @param turnOutputPort presentation of the streamed turn and the tool calls
   * @param compactor compacts the history when it gets too long
   * @param systemPromptBuilder builds the system message of every request
   * @param cancellation cancellation request set by {@link CancelTurnService}
   * @param policy limits of the loop
   * @param mapper converts outcomes into results
   */
  public ToolLoop(
      ConversationPort conversationPort,
      SessionRegistrar sessionRegistrar,
      ChatModelPort chatModelPort,
      ToolCallGuard toolCallGuard,
      TurnOutputPort turnOutputPort,
      ConversationCompactor compactor,
      SystemPromptBuilder systemPromptBuilder,
      TurnCancellation cancellation,
      AgentPolicy policy,
      TurnApplicationMapper mapper) {
    this.conversationPort = conversationPort;
    this.sessionRegistrar = sessionRegistrar;
    this.chatModelPort = chatModelPort;
    this.toolCallGuard = toolCallGuard;
    this.turnOutputPort = turnOutputPort;
    this.compactor = compactor;
    this.systemPromptBuilder = systemPromptBuilder;
    this.cancellation = cancellation;
    this.policy = policy;
    this.mapper = mapper;
  }

  /**
   * Runs the turn until the model answers without tool calls.
   *
   * @param command the turn
   * @param tools tools offered to the model; calls of other tools are rejected
   * @return result of the turn
   * @throws AgentLimitExceededException if the turn needs too many requests or the model keeps
   *     sending calls that cannot be read
   */
  public TurnResult run(ToolTurn command, List<ToolSpec> tools) {
    cancellation.start();
    try {
      return runTurn(command, tools);
    } finally {
      cancellation.finish();
    }
  }

  private TurnResult runTurn(ToolTurn command, List<ToolSpec> tools) {
    Map<String, ToolSpec> toolsByName = tools.stream()
        .collect(Collectors.toMap(ToolSpec::name, Function.identity()));
    TurnProgress progress = new TurnProgress(new ChatMessage(Role.USER, command.text()));
    for (int step = 0; step < policy.maxIterations(); step++) {
      Step stepResult = runStep(command, tools, progress, step == 0);
      ChatCompletion completion = stepResult.completion();
      List<ToolCall> calls = stepResult.calls();
      if (calls.isEmpty()) {
        return finish(command, completion, completion.status(), progress);
      }

      progress.countToolStep(
          calls.stream().noneMatch(call -> toolsByName.containsKey(call.name())));
      executeTools(command, calls, toolsByName, completion.toolCallError());
      if (cancellation.isRequested()) {
        return finish(command, completion, TurnStatus.CANCELLED, progress);
      }
      if (progress.parseFailures >= policy.maxParseFailures()) {
        throw new AgentLimitExceededException(
            AgentLimitExceededException.Limit.PARSE_FAILURES, policy.maxParseFailures());
      }
      compactIfNeeded(command);
    }
    throw new AgentLimitExceededException(
        AgentLimitExceededException.Limit.ITERATIONS, policy.maxIterations());
  }

  private Step runStep(ToolTurn command, List<ToolSpec> tools,
      TurnProgress progress, boolean firstStep) {
    List<ChatMessage> messages = requestMessages(command, tools);
    if (firstStep) {
      messages.add(progress.userMessage);
    }
    if (TurnTools.hasPlanTool(tools)) {
      remindOfPlan(messages);
    }
    StringBuilder thinking = new StringBuilder();
    ChatCompletion completion = cancellation.isRequested()
        ? ChatCompletion.cancelledBeforeStart()
        : chatModelPort.stream(
            new ChatRequest(
                command.provider(), command.model(), messages, command.thinkingEnabled(), tools),
            chunk -> present(chunk, thinking));
    progress.add(completion);
    if (firstStep) {
      sessionRegistrar.registerIfNew(command.sessionId(), command.workingDirectory(),
          command.provider(), command.model(), command.text(), command.memoryEnabled(),
          command.knowledgeEnabled(), command.agentAutostart());
      conversationPort.append(command.sessionId(), progress.userMessage);
    }
    List<ToolCall> calls = completion.status() == TurnStatus.COMPLETED
        ? requestedCalls(completion) : List.of();
    conversationPort.append(command.sessionId(),
        ChatMessage.assistant(completion.historyContent(), calls, completion.providerState()));
    if (!thinking.isEmpty()) {
      conversationPort.recordThinking(command.sessionId(), thinking.toString());
    }
    return new Step(completion, calls);
  }

  private List<ChatMessage> requestMessages(ToolTurn command, List<ToolSpec> tools) {
    return systemPromptBuilder.requestMessages(
        TurnTools.promptContext(command, tools, command.text()),
        conversationPort.history(command.sessionId()));
  }

  /**
   * Adds the reminder to the request only: with the rule in the system prompt alone qwen3.5
   * mostly writes the plan as its answer, which the user cannot approve.
   */
  private static void remindOfPlan(List<ChatMessage> messages) {
    for (int i = messages.size() - 1; i >= 0; i--) {
      if (messages.get(i).role() == Role.USER) {
        messages.set(i, new ChatMessage(Role.USER, messages.get(i).content() + PLAN_REMINDER));
        return;
      }
    }
  }

  private static List<ToolCall> requestedCalls(ChatCompletion completion) {
    if (completion.toolCalls().isEmpty() && completion.toolCallError() != null) {
      return List.of(ToolCall.parseError());
    }
    return completion.toolCalls();
  }

  private void executeTools(ToolTurn command, List<ToolCall> calls,
      Map<String, ToolSpec> toolsByName, @Nullable String toolCallError) {
    int next = 0;
    while (next < calls.size()) {
      ToolCall call = calls.get(next);
      List<ToolCall> agents = calls.stream().skip(next)
          .takeWhile(agent -> runsAgent(toolsByName.get(agent.name()))).toList();
      if (cancellation.isRequested()) {
        append(command, ToolResult.rejected(call, CANCELLED_OUTPUT));
        next++;
      } else if (agents.size() > 1) {
        executeAgents(command, agents, toolsByName);
        next += agents.size();
      } else {
        turnOutputPort.onToolCall(call);
        ToolResult result = executeTool(command, call, toolsByName, toolCallError);
        turnOutputPort.onToolResult(result);
        append(command, result);
        next++;
      }
    }
  }

  private static boolean runsAgent(@Nullable ToolSpec tool) {
    return tool != null && ToolCallGuard.runsAgent(tool);
  }

  private void append(ToolTurn command, ToolResult result) {
    conversationPort.append(command.sessionId(), ChatMessage.toolResult(result));
  }

  /** Shows the results as they come and stores them in the order of the calls. */
  private void executeAgents(ToolTurn command, List<ToolCall> calls,
      Map<String, ToolSpec> toolsByName) {
    calls.forEach(turnOutputPort::onToolCall);
    try (ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor()) {
      List<CompletableFuture<ToolResult>> results = new ArrayList<>();
      for (ToolCall call : calls) {
        Supplier<ToolResult> agent = toolCallGuard.prepare(
            command, Objects.requireNonNull(toolsByName.get(call.name())), call);
        results.add(CompletableFuture.supplyAsync(() -> executeAgent(call, agent), threads));
      }
      results.forEach(result -> append(command, result.join()));
    }
  }

  /** The failure of one agent must not take the results of the others with it. */
  private ToolResult executeAgent(ToolCall call, Supplier<ToolResult> agent) {
    ToolResult result;
    try {
      result = agent.get();
    } catch (RuntimeException e) {
      result = ToolResult.rejected(call, "The agent failed: " + e.getMessage());
    }
    turnOutputPort.onToolResult(result);
    return result;
  }

  private ToolResult executeTool(ToolTurn command, ToolCall call,
      Map<String, ToolSpec> toolsByName, @Nullable String toolCallError) {
    ToolSpec tool = toolsByName.get(call.name());
    if (tool != null) {
      return toolCallGuard.execute(command, tool, call);
    }
    if (ToolCall.PARSE_ERROR.equals(call.name()) && toolCallError != null) {
      return ToolResult.rejected(call, TOOL_ERROR_PREFIX + toolCallError + TOOL_ERROR_SUFFIX);
    }
    return ToolResult.rejected(call, unknownToolMessage(call, toolsByName.keySet()));
  }

  private TurnResult finish(ToolTurn command, ChatCompletion last, TurnStatus status,
      TurnProgress progress) {
    ChatCompletion total = new ChatCompletion(last.content(), status,
        new TokenUsage(last.usage().promptTokens(), progress.completionTokens),
        progress.elapsed);
    TurnResult result = mapper.toTurnResult(total);
    turnOutputPort.onComplete(result);
    compactIfNeeded(command);
    return result;
  }

  private void compactIfNeeded(ToolTurn command) {
    compactor.compactIfNeeded(command.sessionId(), command.provider(), command.model())
        .ifPresent(outcome -> turnOutputPort.onCompaction(mapper.toCompactionResult(outcome)));
  }

  private void present(ChatChunk chunk, StringBuilder thinking) {
    switch (chunk) {
      case ChatChunk.Thinking reasoning -> {
        thinking.append(reasoning.text());
        turnOutputPort.onThinking(reasoning.text());
      }
      case ChatChunk.Content content -> turnOutputPort.onContent(content.text());
    }
  }

  private static String unknownToolMessage(ToolCall call, Set<String> toolNames) {
    return "Unknown tool " + call.name() + ". Available tools: "
        + toolNames.stream().sorted().collect(Collectors.joining(", "));
  }

  /** One model request with the tool calls it asked for. */
  private record Step(ChatCompletion completion, List<ToolCall> calls) {
  }

  /** Totals of one turn across its model requests. */
  private static final class TurnProgress {

    private final ChatMessage userMessage;
    private int completionTokens;
    private Duration elapsed = Duration.ZERO;
    private int parseFailures;

    private TurnProgress(ChatMessage userMessage) {
      this.userMessage = userMessage;
    }

    private void add(ChatCompletion completion) {
      completionTokens += completion.usage().completionTokens();
      elapsed = elapsed.plus(completion.elapsed());
    }

    private void countToolStep(boolean onlyUnknownTools) {
      parseFailures = onlyUnknownTools ? parseFailures + 1 : 0;
    }
  }
}
