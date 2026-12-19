package dev.localllm.harness.application.port.out;

import java.util.List;

import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.ToolSpec;

/**
 * The harness tools of one engine turn, bound to its session and working directory.
 *
 * <p>Every call is shown in the turn feed ({@code onToolCall}, {@code onToolResult}) and stored
 * in the session history, as in the turns the harness runs itself. Calls may arrive from several
 * threads at once.
 */
public interface ToolGateway {

  /**
   * Lists the tools of the turn.
   *
   * @return tool descriptions in registration order; empty for a turn without tools
   */
  List<ToolSpec> tools();

  /**
   * Executes a call. Unknown tools and calls after the turn was cancelled are answered with an
   * error result; failures of the tool are returned as an error result, never thrown.
   *
   * @param call the call requested by the engine
   * @return outcome of the call
   */
  ToolResult call(ToolCall call);
}
