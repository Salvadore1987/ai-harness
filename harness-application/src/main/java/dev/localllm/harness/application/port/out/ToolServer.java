package dev.localllm.harness.application.port.out;

import java.net.URI;

/**
 * A running server of the harness tools for one engine process.
 *
 * <p>The server outlives the turns of the process: every turn binds its {@link ToolGateway}, so
 * the calls run in the session, working directory and feed of that turn. A call that arrives
 * while no turn is bound is answered with an error.
 */
public interface ToolServer extends AutoCloseable {

  /**
   * Address the engine connects to, such as {@code http://127.0.0.1:52817/mcp}.
   *
   * @return endpoint
   */
  URI endpoint();

  /**
   * Secret the engine sends as {@code Authorization: Bearer <token>}; never logged or shown.
   *
   * @return access token
   */
  String bearerToken();

  /**
   * Sends the calls to the gateway of the turn that starts now.
   *
   * @param gateway tools of the turn
   */
  void bind(ToolGateway gateway);

  /**
   * Ends the turn: calls still running are interrupted and later calls are rejected until the
   * next {@link #bind}.
   */
  void unbind();

  /**
   * Stops the server and interrupts the calls still running; the port is released.
   */
  @Override
  void close();
}
