package dev.localllm.harness.application.port.out;

import java.util.concurrent.CompletableFuture;

import dev.localllm.harness.application.model.ApprovalDecision;
import dev.localllm.harness.application.model.ApprovalRequest;

/**
 * Asks the user whether a tool call may run, or whether a plan may be carried out.
 */
public interface ApprovalPort {

  /** Name of the tool with which the model asks the user to approve its plan. */
  String PRESENT_PLAN_TOOL = "present_plan";

  /**
   * Shows a question. The harness has at most one open question at a time.
   *
   * @param request the call and the reason of the question
   * @return the answer; the harness cancels it when the turn is cancelled, and the question must
   *     then disappear. With nobody to ask it fails, and the model learns that the user could not
   *     be asked.
   */
  CompletableFuture<ApprovalDecision> request(ApprovalRequest request);
}
