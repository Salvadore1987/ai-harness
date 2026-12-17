package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.port.in.DeleteSessionUseCase;
import dev.localllm.harness.infrastructure.in.rpc.RpcConnection;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.SessionDeleteParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;

/**
 * {@code session.delete}: deletes one stored session; the current session cannot be deleted.
 */
@Component
public class SessionDeleteMethod implements RpcMethod {

  private final DeleteSessionUseCase deleteSessionUseCase;
  private final RpcConnection connection;
  private final RpcMapper mapper;

  /**
   * Creates the method.
   *
   * @param deleteSessionUseCase deletes the session
   * @param connection current session, which is protected
   * @param mapper converts params and results
   */
  public SessionDeleteMethod(
      DeleteSessionUseCase deleteSessionUseCase, RpcConnection connection, RpcMapper mapper) {
    this.deleteSessionUseCase = deleteSessionUseCase;
    this.connection = connection;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "session.delete";
  }

  @Override
  public Object invoke(RpcParams params) {
    SessionId sessionId = mapper.toSessionId(
        RpcParams.required(params.read(SessionDeleteParams.class).sessionId(), "sessionId"));
    return connection.withIdleState(name(), current -> {
      deleteSessionUseCase.execute(
          mapper.toDeleteSessionCommand(sessionId, current.getSessionId()));
      return mapper.toSessionDeleteResult(sessionId);
    });
  }
}
