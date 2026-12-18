package dev.localllm.harness.infrastructure.in.rpc.method;

import java.nio.file.Path;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.ExportMemoryUseCase;
import dev.localllm.harness.infrastructure.in.rpc.RpcConnection;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.MemoryExportParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

/**
 * {@code memory.export}: exports the memory of a session, or the whole memory, to Markdown.
 */
@Component
public class MemoryExportMethod implements RpcMethod {

  private final ExportMemoryUseCase exportMemoryUseCase;
  private final RpcConnection connection;
  private final RpcMapper mapper;

  /**
   * Creates the method.
   *
   * @param exportMemoryUseCase exports the memory
   * @param connection directory a relative path is resolved against without cwd
   * @param mapper converts params and results
   */
  public MemoryExportMethod(
      ExportMemoryUseCase exportMemoryUseCase, RpcConnection connection, RpcMapper mapper) {
    this.exportMemoryUseCase = exportMemoryUseCase;
    this.connection = connection;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "memory.export";
  }

  @Override
  public Object invoke(RpcParams params) {
    MemoryExportParams request = params.read(MemoryExportParams.class);
    Path cwd = request.cwd() == null ? null : RpcParams.directory(request.cwd());
    Path base = cwd == null ? connection.withState(SessionState::getWorkingDirectory) : cwd;
    return mapper.toMemoryExportResult(exportMemoryUseCase.execute(
        mapper.toExportMemoryCommand(cwd, base, request.path())));
  }
}
