package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.RpcWorkflowRuns;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowRunCancelResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowRunIdParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcWorkflowMapper;

/**
 * {@code workflow.run.cancel}: stops the executing run, or a stored one that waits for a
 * decision. The executing run reports its stop with {@code workflow.run.changed}.
 */
@Component
public class WorkflowRunCancelMethod implements RpcMethod {

  private final RpcWorkflowRuns runs;
  private final RpcWorkflowMapper mapper;

  /**
   * Creates the method.
   *
   * @param runs prepares and executes the run
   * @param mapper converts params and results
   */
  public WorkflowRunCancelMethod(RpcWorkflowRuns runs, RpcWorkflowMapper mapper) {
    this.runs = runs;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "workflow.run.cancel";
  }

  @Override
  public Object invoke(RpcParams params) {
    return new WorkflowRunCancelResult(
        runs.cancel(mapper.toRunId(params.read(WorkflowRunIdParams.class).runId())));
  }
}
