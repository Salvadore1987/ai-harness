package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.SaveAnswerUseCase;
import dev.localllm.harness.infrastructure.in.rpc.RpcConnection;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.AnswerSaveParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;

/**
 * {@code answer.save}: writes the last answer of the current session to a file.
 */
@Component
public class AnswerSaveMethod implements RpcMethod {

  private final SaveAnswerUseCase saveAnswerUseCase;
  private final RpcConnection connection;
  private final RpcMapper mapper;

  /**
   * Creates the method.
   *
   * @param saveAnswerUseCase writes the answer
   * @param connection current session
   * @param mapper converts params and results
   */
  public AnswerSaveMethod(
      SaveAnswerUseCase saveAnswerUseCase, RpcConnection connection, RpcMapper mapper) {
    this.saveAnswerUseCase = saveAnswerUseCase;
    this.connection = connection;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "answer.save";
  }

  @Override
  public Object invoke(RpcParams params) {
    AnswerSaveParams request = params.read(AnswerSaveParams.class);
    String path = RpcParams.required(request.path(), "path").strip();
    boolean skipCurrentTurn = Boolean.TRUE.equals(request.skipCurrentTurn());
    return connection.withSession(name(), current -> mapper.toSavedAnswerDto(
        saveAnswerUseCase.execute(mapper.toSaveAnswerCommand(current, path, skipCurrentTurn))));
  }
}
