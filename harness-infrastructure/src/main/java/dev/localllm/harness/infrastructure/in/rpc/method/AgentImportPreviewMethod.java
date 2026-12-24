package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.PreviewAgentImportQuery;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentImportPreviewParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcAgentMapper;

/**
 * {@code agent.import.preview}: reads an agent from a file and stores nothing; {@code agent.save}
 * does that.
 */
@Component
public class AgentImportPreviewMethod implements RpcMethod {

  private final PreviewAgentImportQuery previewAgentImportQuery;
  private final RpcAgentMapper mapper;

  /**
   * Creates the method.
   *
   * @param previewAgentImportQuery reads the file
   * @param mapper converts params and results
   */
  public AgentImportPreviewMethod(
      PreviewAgentImportQuery previewAgentImportQuery, RpcAgentMapper mapper) {
    this.previewAgentImportQuery = previewAgentImportQuery;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "agent.import.preview";
  }

  @Override
  public Object invoke(RpcParams params) {
    AgentImportPreviewParams request = params.read(AgentImportPreviewParams.class);
    return mapper.toImportPreviewResult(previewAgentImportQuery.execute(mapper.toImportCriteria(
        RpcParams.directory(request.cwd()), RpcParams.required(request.path(), "path"))));
  }
}
