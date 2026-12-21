package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.infrastructure.in.rpc.RpcTurns;
import dev.localllm.harness.infrastructure.in.rpc.RpcWorkflowRuns;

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
  private final RpcWorkflowRuns workflowRuns;

  /**
   * Creates the method.
   *
   * @param turns the running turn
   * @param workflowRuns the executing workflow run
   */
  public ShutdownMethod(RpcTurns turns, RpcWorkflowRuns workflowRuns) {
    this.turns = turns;
    this.workflowRuns = workflowRuns;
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
    workflowRuns.cancelAndAwait();
    return new ShutdownResult();
  }
}
