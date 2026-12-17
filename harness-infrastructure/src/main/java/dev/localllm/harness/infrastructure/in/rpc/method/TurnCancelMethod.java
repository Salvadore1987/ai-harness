package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.RpcTurns;
import dev.localllm.harness.infrastructure.in.rpc.dto.TurnCancelParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;

/**
 * {@code turn.cancel}: asks the running turn to stop; it ends with {@code turn.complete} and
 * status {@code cancelled}. A turn that is not running is reported as not cancelled.
 */
@Component
public class TurnCancelMethod implements RpcMethod {

  private final RpcTurns turns;
  private final RpcMapper mapper;

  /**
   * Creates the method.
   *
   * @param turns the running turn
   * @param mapper builds the result
   */
  public TurnCancelMethod(RpcTurns turns, RpcMapper mapper) {
    this.turns = turns;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "turn.cancel";
  }

  @Override
  public Object invoke(RpcParams params) {
    String turnId = RpcParams.required(params.read(TurnCancelParams.class).turnId(), "turnId");
    return mapper.toTurnCancelResult(turns.cancel(turnId.strip()));
  }
}
