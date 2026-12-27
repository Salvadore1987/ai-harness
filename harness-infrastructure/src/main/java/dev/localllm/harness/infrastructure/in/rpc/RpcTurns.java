package dev.localllm.harness.infrastructure.in.rpc;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import com.fasterxml.uuid.Generators;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.port.in.CancelTurnUseCase;
import dev.localllm.harness.application.port.in.ExpandSkillQuery;
import dev.localllm.harness.application.port.in.InitProjectUseCase;
import dev.localllm.harness.application.port.in.RunAgentTurnUseCase;
import dev.localllm.harness.application.port.in.SendMessageUseCase;
import dev.localllm.harness.infrastructure.in.rpc.dto.TurnCompleteParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.TurnErrorParams;
import dev.localllm.harness.infrastructure.in.rpc.handlers.RpcErrorReporter;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcNotificationMapper;
import dev.localllm.harness.infrastructure.in.shared.FileMentionExpander;
import dev.localllm.harness.infrastructure.in.shared.SessionMode;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

/**
 * Runs the turns of the desktop client, one at a time.
 *
 * <p>{@code turn.send} only prepares a turn and answers with its id; the turn starts on its own
 * virtual thread after that answer is written, so no {@code turn.*} notification can overtake
 * it. The turn works on a copy of the conversation taken when it was prepared. The last
 * notification of a turn is {@code turn.complete}, or {@code turn.error} if it failed; it is sent
 * after the turn has stopped blocking other requests, so the client may change the session as
 * soon as it arrives.
 */
@Component
public class RpcTurns {

  private static final Logger log = LoggerFactory.getLogger(RpcTurns.class);
  private static final Duration STOP_TIMEOUT = Duration.ofSeconds(10);

  private final RpcConnection connection;
  private final SendMessageUseCase sendMessageUseCase;
  private final RunAgentTurnUseCase runAgentTurnUseCase;
  private final InitProjectUseCase initProjectUseCase;
  private final ExpandSkillQuery expandSkillQuery;
  private final CancelTurnUseCase cancelTurnUseCase;
  private final FileMentionExpander fileMentionExpander;
  private final RpcTurnOutputAdapter output;
  private final RpcNotifier notifier;
  private final RpcNotificationMapper notifications;
  private final RpcErrorReporter errorReporter;
  private final RpcMapper mapper;

  private @Nullable Turn pending;
  private @Nullable Turn running;
  private @Nullable Thread runningThread;

  /**
   * Creates the turn runner.
   *
   * @param connection conversation of the client and the running turn
   * @param sendMessageUseCase runs a chat turn
   * @param runAgentTurnUseCase runs an agent turn
   * @param initProjectUseCase runs the agent turn of {@code project.init}
   * @param expandSkillQuery builds the message of a skill call
   * @param cancelTurnUseCase stops the running turn
   * @param fileMentionExpander attaches the mentioned files
   * @param output presents the turn as notifications
   * @param notifier sends {@code turn.error} and warnings
   * @param notifications builds their params
   * @param errorReporter turns a failure into a code and a message
   * @param mapper builds the commands
   */
  public RpcTurns(
      RpcConnection connection,
      SendMessageUseCase sendMessageUseCase,
      RunAgentTurnUseCase runAgentTurnUseCase,
      InitProjectUseCase initProjectUseCase,
      ExpandSkillQuery expandSkillQuery,
      CancelTurnUseCase cancelTurnUseCase,
      FileMentionExpander fileMentionExpander,
      RpcTurnOutputAdapter output,
      RpcNotifier notifier,
      RpcNotificationMapper notifications,
      RpcErrorReporter errorReporter,
      RpcMapper mapper) {
    this.connection = connection;
    this.sendMessageUseCase = sendMessageUseCase;
    this.runAgentTurnUseCase = runAgentTurnUseCase;
    this.initProjectUseCase = initProjectUseCase;
    this.expandSkillQuery = expandSkillQuery;
    this.cancelTurnUseCase = cancelTurnUseCase;
    this.fileMentionExpander = fileMentionExpander;
    this.output = output;
    this.notifier = notifier;
    this.notifications = notifications;
    this.errorReporter = errorReporter;
    this.mapper = mapper;
  }

  /**
   * Prepares a turn of the current session; {@link #startPrepared} runs it.
   *
   * @param text user message; with a skill, the arguments of the call
   * @param skill skill to call, or {@code null}
   * @param files absolute paths of the files the user attached
   * @return id of the turn
   * @throws RpcProtocolException if one of the files cannot be attached
   * @throws dev.localllm.harness.application.exception.TurnInProgressException if a turn runs
   * @throws dev.localllm.harness.application.exception.SkillNotFoundException if the session
   *     sees no such skill
   * @throws NoActiveSessionException before {@code session.start} or {@code session.resume}
   */
  public String prepare(String text, @Nullable String skill, List<String> files) {
    return connection.withSession("turn.send", state -> {
      FileMentionExpander.Expansion expansion =
          fileMentionExpander.expand(text, state.getWorkingDirectory());
      FileMentionExpander.Expansion attached =
          fileMentionExpander.attach(expansion.text(), files.stream().map(Path::of).toList());
      if (!attached.problems().isEmpty()) {
        throw new RpcProtocolException(RpcProtocol.INVALID_PARAMS,
            "Не удалось приложить " + String.join("; ", attached.problems()), null);
      }
      String message = skill == null ? attached.text()
          : expandSkillQuery.execute(mapper.toExpandSkillCriteria(
              state.getWorkingDirectory(), skill, attached.text())).text();
      String turnId = Generators.timeBasedEpochGenerator().generate().toString();
      connection.beginTurn(turnId);
      synchronized (this) {
        pending = new Turn(
            turnId, state.copy(), message, FileMentionExpander.typed(text),
            expansion.problems(), false);
      }
      return turnId;
    });
  }

  /**
   * Prepares the agent turn that writes the project rules; {@link #startPrepared} runs it.
   * The turn runs in the mode of the session, {@code plan} becomes {@code manual}.
   *
   * @return id of the turn
   * @throws dev.localllm.harness.application.exception.TurnInProgressException if a turn runs
   * @throws NoActiveSessionException before {@code session.start} or {@code session.resume}
   */
  public String prepareInit() {
    return connection.withSession("project.init", state -> {
      String turnId = Generators.timeBasedEpochGenerator().generate().toString();
      connection.beginTurn(turnId);
      synchronized (this) {
        pending = new Turn(turnId, state.copy(), "", "", List.of(), true);
      }
      return turnId;
    });
  }

  /**
   * Starts the prepared turn, if there is one.
   */
  public synchronized void startPrepared() {
    Turn turn = pending;
    if (turn == null) {
      return;
    }
    pending = null;
    running = turn;
    runningThread = Thread.ofVirtual().name("rpc-turn-" + turn.id()).start(() -> run(turn));
  }

  /**
   * Asks the running turn to stop; it still ends with {@code turn.complete}.
   *
   * @param turnId the turn to stop
   * @return {@code false} if that turn is not running
   */
  public boolean cancel(String turnId) {
    SessionId sessionId;
    synchronized (this) {
      Turn turn = running;
      if (turn == null || !turn.id().equals(turnId)) {
        return false;
      }
      sessionId = turn.sessionId();
    }
    cancelTurnUseCase.execute(mapper.toCancelTurnCommand(sessionId));
    log.info("RPC turn {} cancelled", turnId);
    return true;
  }

  /**
   * Stops the running turn and waits for it, for {@code shutdown} and the end of the input.
   */
  public void cancelAndAwait() {
    Turn turn;
    Thread thread;
    synchronized (this) {
      turn = running;
      thread = runningThread;
    }
    if (turn == null || thread == null) {
      return;
    }
    cancel(turn.id());
    try {
      if (!thread.join(STOP_TIMEOUT)) {
        log.warn("RPC turn {} did not stop in {}", turn.id(), STOP_TIMEOUT);
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  private void run(Turn turn) {
    output.begin(turn.id());
    TurnErrorParams failure = null;
    TurnCompleteParams completion;
    try {
      turn.problems().forEach(problem -> notifier.log(RpcNotifier.WARN, problem));
      if (turn.init()) {
        initProjectUseCase.execute(mapper.toInitProjectCommand(turn.state()));
      } else if (turn.state().getMode() != SessionMode.CHAT) {
        runAgentTurnUseCase.execute(mapper.toRunAgentTurnCommand(
            turn.state(), turn.text(), turn.userText()));
      } else {
        sendMessageUseCase.execute(mapper.toSendMessageCommand(
            turn.state(), turn.text(), turn.userText()));
      }
    } catch (RuntimeException e) {
      failure = notifications.toTurnError(turn.id(), errorReporter.toError(e));
    } finally {
      completion = output.end();
      synchronized (this) {
        running = null;
        runningThread = null;
      }
      connection.endTurn();
    }
    if (failure != null) {
      notifier.notify("turn.error", failure);
    } else if (completion != null) {
      notifier.notify("turn.complete", completion);
    }
  }

  /**
   * A prepared or running turn.
   *
   * @param id turn id
   * @param state conversation as it was when the turn was prepared
   * @param text user message with the mentioned files attached
   * @param userText what the user typed
   * @param problems mentions that could not be attached
   * @param init whether the turn writes the project rules ({@code project.init})
   */
  private record Turn(
      String id, SessionState state, String text, String userText, List<String> problems,
      boolean init) {

    SessionId sessionId() {
      SessionId sessionId = state.getSessionId();
      if (sessionId == null) {
        throw new IllegalStateException("A turn needs a session");
      }
      return sessionId;
    }
  }
}
