package dev.localllm.harness.application.service;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.model.ToolTurn;
import dev.localllm.harness.application.port.out.ToolGateway;
import dev.localllm.harness.application.port.out.TurnOutputPort;

/**
 * Tools of one engine turn: executes the calls in the session and working directory of the turn,
 * shows them in the feed and stores every call with its result in the history.
 *
 * <p>The user message is stored before the first call, so the history keeps the order of the
 * turn; a call and its result are stored together, even when calls run in parallel.
 */
class TurnToolGateway implements ToolGateway {

  private static final String CANCELLED_OUTPUT = "Cancelled by the user before execution";

  private final ToolTurn turn;
  private final List<ToolSpec> tools;
  private final Map<String, ToolSpec> toolsByName;
  private final ToolCallGuard toolCallGuard;
  private final TurnOutputPort turnOutputPort;
  private final TurnCancellation cancellation;
  private final EngineTurnRecord record;

  /**
   * Creates the gateway of one turn.
   *
   * @param turn the turn
   * @param tools tools of the turn
   * @param toolCallGuard runs the calls the user allows
   * @param turnOutputPort shows the calls
   * @param cancellation cancellation request of the turn
   * @param record stores the calls after the user message
   */
  TurnToolGateway(ToolTurn turn, List<ToolSpec> tools, ToolCallGuard toolCallGuard,
      TurnOutputPort turnOutputPort, TurnCancellation cancellation, EngineTurnRecord record) {
    this.turn = turn;
    this.tools = List.copyOf(tools);
    this.toolsByName = tools.stream()
        .collect(Collectors.toUnmodifiableMap(ToolSpec::name, Function.identity()));
    this.toolCallGuard = toolCallGuard;
    this.turnOutputPort = turnOutputPort;
    this.cancellation = cancellation;
    this.record = record;
  }

  @Override
  public List<ToolSpec> tools() {
    return tools;
  }

  @Override
  public ToolResult call(ToolCall call) {
    ToolResult result;
    ToolSpec tool = toolsByName.get(call.name());
    if (tool == null) {
      result = ToolResult.rejected(call, unknownToolMessage(call));
    } else if (cancellation.isRequested()) {
      result = ToolResult.rejected(call, CANCELLED_OUTPUT);
    } else {
      record.start();
      turnOutputPort.onToolCall(call);
      result = toolCallGuard.execute(turn, tool, call);
      turnOutputPort.onToolResult(result);
    }
    record.append(ChatMessage.assistant("", List.of(call)), ChatMessage.toolResult(result));
    return result;
  }

  private String unknownToolMessage(ToolCall call) {
    return "Unknown tool " + call.name() + ". Available tools: "
        + toolsByName.keySet().stream().sorted().collect(Collectors.joining(", "));
  }
}
