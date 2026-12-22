package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.dto.command.StartWorkflowRunCommand;
import dev.localllm.harness.application.dto.result.StartedWorkflowRunResult;
import dev.localllm.harness.application.port.in.StartWorkflowRunUseCase;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.RpcWorkflowRuns;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowRunStartParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcWorkflowMapper;

/**
 * {@code workflow.run.start}: checks a workflow and answers with the id of its new run; the run
 * executes after that answer and is reported by {@code workflow.run.*} notifications.
 */
@Component
public class WorkflowRunStartMethod implements RpcMethod {

  private final StartWorkflowRunUseCase startUseCase;
  private final RpcWorkflowRuns runs;
  private final RpcWorkflowMapper mapper;

  /**
   * Creates the method.
   *
   * @param startUseCase checks and stores the run
   * @param runs prepares and executes the run
   * @param mapper converts params and results
   */
  public WorkflowRunStartMethod(
      StartWorkflowRunUseCase startUseCase,
      RpcWorkflowRuns runs,
      RpcWorkflowMapper mapper) {
    this.startUseCase = startUseCase;
    this.runs = runs;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "workflow.run.start";
  }

  @Override
  public Object invoke(RpcParams params) {
    WorkflowRunStartParams request = params.read(WorkflowRunStartParams.class);
    StartWorkflowRunCommand command = mapper.toStartCommand(
        RpcParams.required(request.name(), "name"), RpcParams.directory(request.cwd()),
        RpcParams.required(request.input(), "input"));
    return mapper.toStartResult(runs.prepare(name(), () -> startUseCase.execute(command),
        StartedWorkflowRunResult::runId));
  }

  @Override
  public void afterResponse() {
    runs.startPrepared();
  }
}
