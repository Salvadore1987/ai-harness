package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.ListWorkflowRunsQuery;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.SessionDirectoryParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcWorkflowMapper;

/**
 * {@code workflow.run.list}: runs in a directory, newest first.
 */
@Component
public class WorkflowRunListMethod implements RpcMethod {

  private final ListWorkflowRunsQuery listRunsQuery;
  private final RpcWorkflowMapper mapper;

  /**
   * Creates the method.
   *
   * @param listRunsQuery lists the runs
   * @param mapper converts params and results
   */
  public WorkflowRunListMethod(ListWorkflowRunsQuery listRunsQuery, RpcWorkflowMapper mapper) {
    this.listRunsQuery = listRunsQuery;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "workflow.run.list";
  }

  @Override
  public Object invoke(RpcParams params) {
    SessionDirectoryParams request = params.read(SessionDirectoryParams.class);
    return mapper.toRunListResult(listRunsQuery.execute(
        mapper.toListRunsCriteria(RpcParams.directory(request.cwd()))));
  }
}
