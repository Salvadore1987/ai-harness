package dev.localllm.harness.infrastructure.in.rpc.method;

import java.util.function.Function;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.dto.command.DecideWorkflowNodeCommand;
import dev.localllm.harness.application.model.WorkflowRunId;
import dev.localllm.harness.application.port.in.DecideWorkflowNodeUseCase;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.RpcWorkflowRuns;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowRunDecideParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowRunIdResult;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcWorkflowMapper;

/**
 * {@code workflow.run.decide}: stores the decision of the user; the run goes on after the answer.
 */
@Component
public class WorkflowRunDecideMethod implements RpcMethod {

  private final DecideWorkflowNodeUseCase decideUseCase;
  private final RpcWorkflowRuns runs;
  private final RpcWorkflowMapper mapper;

  /**
   * Creates the method.
   *
   * @param decideUseCase stores the decision
   * @param runs prepares and executes the run
   * @param mapper converts params and results
   */
  public WorkflowRunDecideMethod(
      DecideWorkflowNodeUseCase decideUseCase,
      RpcWorkflowRuns runs,
      RpcWorkflowMapper mapper) {
    this.decideUseCase = decideUseCase;
    this.runs = runs;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "workflow.run.decide";
  }

  @Override
  public Object invoke(RpcParams params) {
    WorkflowRunDecideParams request = params.read(WorkflowRunDecideParams.class);
    WorkflowRunId id = mapper.toRunId(request.runId());
    String comment = request.comment();
    DecideWorkflowNodeCommand command = mapper.toDecideCommand(id,
        RpcParams.required(request.nodeId(), "nodeId"),
        RpcParams.required(request.outcome(), "outcome"), comment == null ? "" : comment);
    runs.prepare(name(), () -> {
      decideUseCase.execute(command);
      return id;
    }, Function.identity());
    return new WorkflowRunIdResult(id.toString());
  }

  @Override
  public void afterResponse() {
    runs.startPrepared();
  }
}
