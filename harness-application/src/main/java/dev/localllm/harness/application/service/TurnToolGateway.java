package dev.localllm.harness.application.service;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.model.ToolTurn;
import dev.localllm.harness.application.port.out.ToolExecutorPort;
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
  private final Set<String> toolNames;
  private final ToolExecutorPort toolExecutorPort;
  private final TurnOutputPort turnOutputPort;
  private final TurnCancellation cancellation;
  private final EngineTurnRecord record;

  /**
   * Creates the gateway of one turn.
   *
   * @param turn the turn
   * @param tools tools of the turn
   * @param toolExecutorPort executes the calls
   * @param turnOutputPort shows the calls
   * @param cancellation cancellation request of the turn
   * @param record stores the calls after the user message
   */
  TurnToolGateway(ToolTurn turn, List<ToolSpec> tools, ToolExecutorPort toolExecutorPort,
      TurnOutputPort turnOutputPort, TurnCancellation cancellation, EngineTurnRecord record) {
    this.turn = turn;
    this.tools = List.copyOf(tools);
    this.toolNames = tools.stream().map(ToolSpec::name).collect(Collectors.toUnmodifiableSet());
    this.toolExecutorPort = toolExecutorPort;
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
    if (!toolNames.contains(call.name())) {
      result = ToolResult.rejected(call, unknownToolMessage(call));
    } else if (cancellation.isRequested()) {
      result = ToolResult.rejected(call, CANCELLED_OUTPUT);
    } else {
      record.start();
      turnOutputPort.onToolCall(call);
      result = toolExecutorPort.execute(call, turn.sessionId(), turn.workingDirectory());
      turnOutputPort.onToolResult(result);
    }
    record.append(ChatMessage.assistant("", List.of(call)), ChatMessage.toolResult(result));
    return result;
  }

  private String unknownToolMessage(ToolCall call) {
    return "Unknown tool " + call.name() + ". Available tools: "
        + toolNames.stream().sorted().collect(Collectors.joining(", "));
  }
}
