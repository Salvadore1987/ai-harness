package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.ExportSessionUseCase;
import dev.localllm.harness.infrastructure.in.rpc.RpcConnection;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.SessionExportParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;

/**
 * {@code session.export}: the whole session as a Markdown document, written to a file on request.
 */
@Component
public class SessionExportMethod implements RpcMethod {

  private final ExportSessionUseCase exportSessionUseCase;
  private final RpcConnection connection;
  private final RpcMapper mapper;

  /**
   * Creates the method.
   *
   * @param exportSessionUseCase exports the session
   * @param connection current session, used when the params name none
   * @param mapper converts params and results
   */
  public SessionExportMethod(
      ExportSessionUseCase exportSessionUseCase, RpcConnection connection, RpcMapper mapper) {
    this.exportSessionUseCase = exportSessionUseCase;
    this.connection = connection;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "session.export";
  }

  @Override
  public Object invoke(RpcParams params) {
    SessionExportParams request = params.read(SessionExportParams.class);
    String storedSession = request.sessionId();
    if (storedSession != null) {
      return mapper.toSessionExportResult(exportSessionUseCase.execute(
          mapper.toExportSessionCommand(mapper.toSessionId(storedSession), request)));
    }
    return connection.withSession(name(), current -> mapper.toSessionExportResult(
        exportSessionUseCase.execute(mapper.toExportSessionCommand(current, request))));
  }
}
