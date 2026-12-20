package dev.localllm.harness.infrastructure.in.rpc;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

import com.fasterxml.uuid.Generators;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.model.ApprovalDecision;
import dev.localllm.harness.application.model.ApprovalReason;
import dev.localllm.harness.application.model.ApprovalRequest;
import dev.localllm.harness.application.model.PermissionMode;
import dev.localllm.harness.application.port.out.ApprovalPort;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcNotificationMapper;
import dev.localllm.harness.infrastructure.out.tools.EditPreview;

/**
 * Asks the desktop client whether a tool call may run: {@code approval.requested} carries the
 * question, {@code approval.respond} the answer. The harness has one open question at most.
 *
 * <p>Cancelling the turn, which the end of the connection does too, cancels the answer; the
 * client drops the question when the turn ends.
 */
@Component
public class RpcApprovalAdapter implements ApprovalPort {

  private final RpcConnection connection;
  private final RpcNotifier notifier;
  private final RpcNotificationMapper notifications;
  private final RpcMapper mapper;
  private final AtomicReference<@Nullable Question> open = new AtomicReference<>();

  /**
   * Creates the adapter.
   *
   * @param connection conversation of the client and the running turn
   * @param notifier sends the questions
   * @param notifications builds their params
   * @param mapper converts the mode chosen with a plan
   */
  public RpcApprovalAdapter(RpcConnection connection, RpcNotifier notifier,
      RpcNotificationMapper notifications, RpcMapper mapper) {
    this.connection = connection;
    this.notifier = notifier;
    this.notifications = notifications;
    this.mapper = mapper;
  }

  @Override
  public CompletableFuture<ApprovalDecision> request(ApprovalRequest request) {
    String turnId = connection.activeTurnId();
    if (turnId == null) {
      return CompletableFuture.failedFuture(
          new IllegalStateException("No turn of the client runs, there is nobody to ask"));
    }
    Question question = new Question(
        Generators.timeBasedEpochGenerator().generate().toString(),
        request.reason() == ApprovalReason.PLAN, new CompletableFuture<>());
    open.set(question);
    notifier.notify("approval.requested", notifications.toApprovalRequested(
        turnId, question.id(), request,
        EditPreview.diff(request.call(), request.workingDirectory()).orElse(null)));
    return question.answer();
  }

  /**
   * Passes the answer of the user to the waiting call. An approved plan also moves the session
   * to the chosen mode and reports it with {@code session.modeChanged}.
   *
   * @param approvalId id of the question
   * @param decision the answer
   * @return {@code false} if that question is no longer open
   */
  public boolean respond(String approvalId, ApprovalDecision decision) {
    // Under the lock of the connection the turn cannot end, so the mode stays with its session.
    return connection.withState(state -> {
      Question question = open.get();
      if (question == null || !question.id().equals(approvalId)
          || !question.answer().complete(decision)) {
        return false;
      }
      PermissionMode mode = question.plan() ? decision.planMode() : null;
      if (mode != null) {
        state.setMode(mapper.toSessionMode(mode));
        notifier.notify("session.modeChanged",
            notifications.toSessionModeChanged(state.getMode()));
      }
      return true;
    });
  }

  /**
   * A question sent to the client.
   *
   * @param id id to answer with
   * @param plan whether it asks about a plan
   * @param answer completed by the client, cancelled with the turn
   */
  private record Question(String id, boolean plan, CompletableFuture<ApprovalDecision> answer) {
  }
}
