package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.CompactSessionUseCase;
import dev.localllm.harness.infrastructure.in.rpc.RpcConnection;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;

/**
 * {@code session.compact}: summarizes the older part of the current session.
 */
@Component
public class SessionCompactMethod implements RpcMethod {

  private final CompactSessionUseCase compactSessionUseCase;
  private final RpcConnection connection;
  private final RpcMapper mapper;

  /**
   * Creates the method.
   *
   * @param compactSessionUseCase compacts the history
   * @param connection current session
   * @param mapper converts results
   */
  public SessionCompactMethod(
      CompactSessionUseCase compactSessionUseCase, RpcConnection connection, RpcMapper mapper) {
    this.compactSessionUseCase = compactSessionUseCase;
    this.connection = connection;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "session.compact";
  }

  @Override
  public Object invoke(RpcParams params) {
    return connection.withIdleSession(name(), current -> mapper.toCompactionDto(
        compactSessionUseCase.execute(mapper.toCompactSessionCommand(current))));
  }
}
