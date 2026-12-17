package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.infrastructure.in.rpc.RpcTurns;

import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.ShutdownResult;

/**
 * {@code shutdown}: cancels the running turn and waits for it, answers with an empty object,
 * then the server stops reading and the process exits with 0; closing the Spring context closes
 * the MCP clients. Allowed before {@code initialize}.
 */
@Component
public class ShutdownMethod implements RpcMethod {

  private final RpcTurns turns;

  /**
   * Creates the method.
   *
   * @param turns the running turn
   */
  public ShutdownMethod(RpcTurns turns) {
    this.turns = turns;
  }

  @Override
  public String name() {
    return "shutdown";
  }

  @Override
  public boolean requiresInitialization() {
    return false;
  }

  @Override
  public boolean runsOnReader() {
    return true;
  }

  @Override
  public boolean endsConnection() {
    return true;
  }

  @Override
  public Object invoke(RpcParams params) {
    turns.cancelAndAwait();
    return new ShutdownResult();
  }
}
