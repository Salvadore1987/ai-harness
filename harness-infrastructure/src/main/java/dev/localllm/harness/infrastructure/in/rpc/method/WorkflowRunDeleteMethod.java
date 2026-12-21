package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.DeleteWorkflowRunUseCase;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowDeletedResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowRunIdParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcWorkflowMapper;

/**
 * {@code workflow.run.delete}: deletes a run that no process works on.
 */
@Component
public class WorkflowRunDeleteMethod implements RpcMethod {

  private final DeleteWorkflowRunUseCase deleteRunUseCase;
  private final RpcWorkflowMapper mapper;

  /**
   * Creates the method.
   *
   * @param deleteRunUseCase deletes the run
   * @param mapper converts params and results
   */
  public WorkflowRunDeleteMethod(
      DeleteWorkflowRunUseCase deleteRunUseCase,
      RpcWorkflowMapper mapper) {
    this.deleteRunUseCase = deleteRunUseCase;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "workflow.run.delete";
  }

  @Override
  public Object invoke(RpcParams params) {
    return new WorkflowDeletedResult(deleteRunUseCase.execute(mapper.toDeleteRunCommand(
        mapper.toRunId(params.read(WorkflowRunIdParams.class).runId()))));
  }
}
