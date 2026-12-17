package dev.localllm.harness.infrastructure.in.rpc.method;

import java.nio.file.Path;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.PurgeSessionsUseCase;
import dev.localllm.harness.infrastructure.in.rpc.RpcConnection;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.SessionDirectoryParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;

/**
 * {@code session.purge}: deletes the stored sessions of a directory; the current session stays.
 */
@Component
public class SessionPurgeMethod implements RpcMethod {

  private final PurgeSessionsUseCase purgeSessionsUseCase;
  private final RpcConnection connection;
  private final RpcMapper mapper;

  /**
   * Creates the method.
   *
   * @param purgeSessionsUseCase deletes the sessions
   * @param connection current session, which is kept
   * @param mapper converts params and results
   */
  public SessionPurgeMethod(
      PurgeSessionsUseCase purgeSessionsUseCase, RpcConnection connection, RpcMapper mapper) {
    this.purgeSessionsUseCase = purgeSessionsUseCase;
    this.connection = connection;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "session.purge";
  }

  @Override
  public Object invoke(RpcParams params) {
    Path cwd = RpcParams.directory(params.read(SessionDirectoryParams.class).cwd());
    return connection.withIdleState(name(), current -> mapper.toPurgeResult(
        purgeSessionsUseCase.execute(mapper.toPurgeSessionsCommand(cwd, current.getSessionId()))));
  }
}
