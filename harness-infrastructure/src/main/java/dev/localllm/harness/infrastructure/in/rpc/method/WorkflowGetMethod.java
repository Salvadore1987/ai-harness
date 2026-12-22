package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.GetWorkflowQuery;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowReferenceParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcWorkflowMapper;

/**
 * {@code workflow.get}: a workflow with the revision of its file and its problems.
 */
@Component
public class WorkflowGetMethod implements RpcMethod {

  private final GetWorkflowQuery getWorkflowQuery;
  private final RpcWorkflowMapper mapper;

  /**
   * Creates the method.
   *
   * @param getWorkflowQuery reads the workflow
   * @param mapper converts params and results
   */
  public WorkflowGetMethod(GetWorkflowQuery getWorkflowQuery, RpcWorkflowMapper mapper) {
    this.getWorkflowQuery = getWorkflowQuery;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "workflow.get";
  }

  @Override
  public Object invoke(RpcParams params) {
    WorkflowReferenceParams request = params.read(WorkflowReferenceParams.class);
    return mapper.toWorkflowDto(getWorkflowQuery.execute(mapper.toGetCriteria(
        RpcParams.required(request.name(), "name"), mapper.toScope(request.scope()),
        RpcParams.directory(request.cwd()))));
  }
}
