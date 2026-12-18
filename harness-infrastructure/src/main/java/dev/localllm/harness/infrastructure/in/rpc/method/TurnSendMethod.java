package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.RpcTurns;
import dev.localllm.harness.infrastructure.in.rpc.dto.TurnSendParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;

/**
 * {@code turn.send}: answers at once with the id of a new turn; the turn starts after that
 * answer and is reported by {@code turn.*} notifications. Chat mode sends the message to the
 * model, agent mode runs the agent loop; {@code @path} mentions attach project files.
 */
@Component
public class TurnSendMethod implements RpcMethod {

  private final RpcTurns turns;
  private final RpcMapper mapper;

  /**
   * Creates the method.
   *
   * @param turns prepares and starts the turn
   * @param mapper builds the result
   */
  public TurnSendMethod(RpcTurns turns, RpcMapper mapper) {
    this.turns = turns;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "turn.send";
  }

  @Override
  public Object invoke(RpcParams params) {
    TurnSendParams request = params.read(TurnSendParams.class);
    String skill = request.skill();
    if (skill == null) {
      return mapper.toTurnSendResult(
          turns.prepare(RpcParams.required(request.text(), "text"), null));
    }
    String text = request.text();
    return mapper.toTurnSendResult(turns.prepare(text == null ? "" : text, skill));
  }

  @Override
  public void afterResponse() {
    turns.startPrepared();
  }
}
