package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.ExportAgentUseCase;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentExportParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcAgentMapper;

/**
 * {@code agent.export}: an agent as a file of its own, written on request.
 */
@Component
public class AgentExportMethod implements RpcMethod {

  private final ExportAgentUseCase exportAgentUseCase;
  private final RpcAgentMapper mapper;

  /**
   * Creates the method.
   *
   * @param exportAgentUseCase exports the agent
   * @param mapper converts params and results
   */
  public AgentExportMethod(ExportAgentUseCase exportAgentUseCase, RpcAgentMapper mapper) {
    this.exportAgentUseCase = exportAgentUseCase;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "agent.export";
  }

  @Override
  public Object invoke(RpcParams params) {
    AgentExportParams request = params.read(AgentExportParams.class);
    return mapper.toExportResult(exportAgentUseCase.execute(mapper.toExportCommand(
        RpcParams.required(request.name(), "name"), mapper.toOptionalScope(request.scope()),
        RpcParams.directory(request.cwd()), Boolean.TRUE.equals(request.modelInherit()),
        request.path())));
  }
}
