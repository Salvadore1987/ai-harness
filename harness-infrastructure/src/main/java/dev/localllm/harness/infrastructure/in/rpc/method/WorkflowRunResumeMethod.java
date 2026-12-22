package dev.localllm.harness.infrastructure.in.rpc.method;

import java.util.function.Function;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.model.WorkflowRunId;
import dev.localllm.harness.application.port.in.ResumeWorkflowRunUseCase;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.RpcWorkflowRuns;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowRunResumeParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowRunIdResult;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcWorkflowMapper;

/**
 * {@code workflow.run.resume}: lets a failed, cancelled or interrupted run go on from its
 * unfinished nodes after the answer; with {@code reload} by the workflow file as it is now.
 */
@Component
public class WorkflowRunResumeMethod implements RpcMethod {

  private final ResumeWorkflowRunUseCase resumeUseCase;
  private final RpcWorkflowRuns runs;
  private final RpcWorkflowMapper mapper;

  /**
   * Creates the method.
   *
   * @param resumeUseCase prepares the run
   * @param runs prepares and executes the run
   * @param mapper converts params and results
   */
  public WorkflowRunResumeMethod(
      ResumeWorkflowRunUseCase resumeUseCase,
      RpcWorkflowRuns runs,
      RpcWorkflowMapper mapper) {
    this.resumeUseCase = resumeUseCase;
    this.runs = runs;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "workflow.run.resume";
  }

  @Override
  public Object invoke(RpcParams params) {
    WorkflowRunResumeParams resume = params.read(WorkflowRunResumeParams.class);
    WorkflowRunId id = mapper.toRunId(resume.runId());
    runs.prepare(name(), () -> {
      resumeUseCase.execute(mapper.toResumeCommand(id, Boolean.TRUE.equals(resume.reload())));
      return id;
    }, Function.identity());
    return new WorkflowRunIdResult(id.toString());
  }

  @Override
  public void afterResponse() {
    runs.startPrepared();
  }
}
