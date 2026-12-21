package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.ListWorkflowsQuery;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.SessionDirectoryParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcWorkflowMapper;

/**
 * {@code workflow.list}: the workflows a project sees, a project one hiding a global one of
 * the same name.
 */
@Component
public class WorkflowListMethod implements RpcMethod {

  private final ListWorkflowsQuery listWorkflowsQuery;
  private final RpcWorkflowMapper mapper;

  /**
   * Creates the method.
   *
   * @param listWorkflowsQuery lists the workflows
   * @param mapper converts params and results
   */
  public WorkflowListMethod(ListWorkflowsQuery listWorkflowsQuery, RpcWorkflowMapper mapper) {
    this.listWorkflowsQuery = listWorkflowsQuery;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "workflow.list";
  }

  @Override
  public Object invoke(RpcParams params) {
    SessionDirectoryParams request = params.read(SessionDirectoryParams.class);
    return mapper.toListResult(listWorkflowsQuery.execute(
        mapper.toListCriteria(RpcParams.directory(request.cwd()))));
  }
}
