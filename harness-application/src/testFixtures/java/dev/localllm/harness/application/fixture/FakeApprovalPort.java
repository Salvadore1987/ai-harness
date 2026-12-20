package dev.localllm.harness.application.fixture;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;

import dev.localllm.harness.application.model.ApprovalDecision;
import dev.localllm.harness.application.model.ApprovalRequest;
import dev.localllm.harness.application.port.out.ApprovalPort;
import dev.localllm.harness.application.port.out.ToolExecutorPort;
import dev.localllm.harness.application.service.ToolCallGuard;
import dev.localllm.harness.application.service.TurnCancellation;

/**
 * User who answers the questions with prepared decisions and consents when there are none left.
 */
public final class FakeApprovalPort implements ApprovalPort {

  private final Deque<CompletableFuture<ApprovalDecision>> answers = new ArrayDeque<>();
  private final List<ApprovalRequest> requests = new CopyOnWriteArrayList<>();

  /**
   * A guard whose user consents to everything, for tests about something else.
   *
   * @param tools executes the calls
   * @param cancellation cancellation request of the turns
   * @return the guard
   */
  public static ToolCallGuard consentingGuard(
      ToolExecutorPort tools, TurnCancellation cancellation) {
    return new ToolCallGuard(tools, new FakeToolCallInspectorPort(),
        new InMemoryPermissionSettingsPort(), new FakeApprovalPort(), cancellation);
  }

  /**
   * Prepares the answer to the next question.
   *
   * @param decision the answer
   * @return this fake
   */
  public FakeApprovalPort answer(ApprovalDecision decision) {
    return answer(CompletableFuture.completedFuture(decision));
  }

  /**
   * Prepares an answer that the test completes itself.
   *
   * @param answer the answer to the next question
   * @return this fake
   */
  public synchronized FakeApprovalPort answer(CompletableFuture<ApprovalDecision> answer) {
    answers.add(answer);
    return this;
  }

  @Override
  public synchronized CompletableFuture<ApprovalDecision> request(ApprovalRequest request) {
    requests.add(request);
    return answers.isEmpty()
        ? CompletableFuture.completedFuture(ApprovalDecision.allow()) : answers.remove();
  }

  /**
   * Questions asked so far, oldest first.
   *
   * @return the questions
   */
  public List<ApprovalRequest> requests() {
    return List.copyOf(requests);
  }
}
