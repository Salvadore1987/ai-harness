package dev.localllm.harness.infrastructure.in.rpc.method;

import java.nio.file.Path;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.ListSessionsQuery;
import dev.localllm.harness.infrastructure.in.rpc.RpcConnection;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.SessionDirectoryParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

/**
 * {@code session.list}: stored sessions of a directory, newest first.
 */
@Component
public class SessionListMethod implements RpcMethod {

  private final ListSessionsQuery listSessionsQuery;
  private final RpcConnection connection;
  private final RpcMapper mapper;

  /**
   * Creates the method.
   *
   * @param listSessionsQuery stored sessions
   * @param connection directory of the conversation, when none is given
   * @param mapper converts params and results
   */
  public SessionListMethod(
      ListSessionsQuery listSessionsQuery, RpcConnection connection, RpcMapper mapper) {
    this.listSessionsQuery = listSessionsQuery;
    this.connection = connection;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "session.list";
  }

  @Override
  public Object invoke(RpcParams params) {
    String cwd = params.read(SessionDirectoryParams.class).cwd();
    Path directory = cwd == null
        ? connection.withState(SessionState::getWorkingDirectory)
        : RpcParams.directory(cwd);
    return mapper.toSessionListResult(
        listSessionsQuery.execute(mapper.toListSessionsCriteria(directory)));
  }
}
