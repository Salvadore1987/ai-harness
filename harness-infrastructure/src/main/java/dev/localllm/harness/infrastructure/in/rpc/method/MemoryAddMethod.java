package dev.localllm.harness.infrastructure.in.rpc.method;

import java.nio.file.Path;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.model.MemoryScope;
import dev.localllm.harness.application.port.in.AddMemoryUseCase;
import dev.localllm.harness.infrastructure.in.rpc.RpcConnection;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.MemoryAddParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

/**
 * {@code memory.add}: saves a fact to the long-term memory.
 */
@Component
public class MemoryAddMethod implements RpcMethod {

  private final AddMemoryUseCase addMemoryUseCase;
  private final RpcConnection connection;
  private final RpcMapper mapper;

  /**
   * Creates the method.
   *
   * @param addMemoryUseCase saves the entry
   * @param connection directory of the connection, for a project entry without cwd
   * @param mapper converts params and results
   */
  public MemoryAddMethod(
      AddMemoryUseCase addMemoryUseCase, RpcConnection connection, RpcMapper mapper) {
    this.addMemoryUseCase = addMemoryUseCase;
    this.connection = connection;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "memory.add";
  }

  @Override
  public Object invoke(RpcParams params) {
    MemoryAddParams request = params.read(MemoryAddParams.class);
    String text = RpcParams.required(request.text(), "text");
    MemoryScope scope = mapper.toMemoryScope(request.scope());
    Path cwd = request.cwd() == null
        ? connection.withState(SessionState::getWorkingDirectory)
        : RpcParams.directory(request.cwd());
    return mapper.toMemoryEntryDto(
        addMemoryUseCase.execute(mapper.toAddMemoryCommand(scope, cwd, text)));
  }
}
