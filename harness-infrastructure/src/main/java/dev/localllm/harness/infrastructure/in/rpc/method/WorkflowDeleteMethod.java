package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.DeleteWorkflowUseCase;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowDeletedResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowReferenceParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcWorkflowMapper;

/**
 * {@code workflow.delete}: deletes the file of a workflow; its runs stay.
 */
@Component
public class WorkflowDeleteMethod implements RpcMethod {

  private final DeleteWorkflowUseCase deleteWorkflowUseCase;
  private final RpcWorkflowMapper mapper;

  /**
   * Creates the method.
   *
   * @param deleteWorkflowUseCase deletes the file
   * @param mapper converts params and results
   */
  public WorkflowDeleteMethod(
      DeleteWorkflowUseCase deleteWorkflowUseCase,
      RpcWorkflowMapper mapper) {
    this.deleteWorkflowUseCase = deleteWorkflowUseCase;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "workflow.delete";
  }

  @Override
  public Object invoke(RpcParams params) {
    WorkflowReferenceParams request = params.read(WorkflowReferenceParams.class);
    return new WorkflowDeletedResult(deleteWorkflowUseCase.execute(mapper.toDeleteCommand(
        RpcParams.required(request.name(), "name"), mapper.toScope(request.scope()),
        RpcParams.directory(request.cwd()))));
  }
}
