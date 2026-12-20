package dev.localllm.harness.infrastructure.in.rpc;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.dto.result.CompactionResult;
import dev.localllm.harness.application.dto.result.KnowledgeProgressResult;
import dev.localllm.harness.application.dto.result.MemoryChangeResult;
import dev.localllm.harness.application.dto.result.TurnResult;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.port.out.TurnOutputPort;
import dev.localllm.harness.infrastructure.in.rpc.dto.TurnCompleteParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcNotificationMapper;

/**
 * Presents a turn to the desktop client as {@code turn.*} notifications tagged with the id of
 * the running turn; the automatic compaction after a turn becomes {@code session.compacted}.
 *
 * <p>{@code turn.complete} is held back: {@link RpcTurns} sends it as the last notification of
 * the turn, once the turn no longer blocks other requests.
 *
 * <p>{@code harness serve} routes the turn output here (ADR-007); one turn runs at a time.
 */
@Component
public class RpcTurnOutputAdapter implements TurnOutputPort {

  private static final Logger log = LoggerFactory.getLogger(RpcTurnOutputAdapter.class);

  private final RpcNotifier notifier;
  private final RpcNotificationMapper mapper;
  private volatile @Nullable String turnId;
  private volatile @Nullable TurnCompleteParams completion;

  /**
   * Creates the adapter.
   *
   * @param notifier sends the notifications
   * @param mapper builds their params
   */
  public RpcTurnOutputAdapter(RpcNotifier notifier, RpcNotificationMapper mapper) {
    this.notifier = notifier;
    this.mapper = mapper;
  }

  /**
   * Tags the following events with a turn.
   *
   * @param id id of the turn that starts
   */
  public void begin(String id) {
    this.turnId = id;
  }

  /**
   * Stops tagging events: the turn has ended.
   *
   * @return params of {@code turn.complete}, {@code null} if the turn did not complete
   */
  public @Nullable TurnCompleteParams end() {
    TurnCompleteParams completed = completion;
    this.completion = null;
    this.turnId = null;
    return completed;
  }

  @Override
  public void onThinking(String text) {
    String id = turnId;
    if (id != null) {
      notifier.notify("turn.thinking", mapper.toTurnText(id, text));
    }
  }

  @Override
  public void onContent(String text) {
    String id = turnId;
    if (id != null) {
      notifier.notify("turn.content", mapper.toTurnText(id, text));
    }
  }

  @Override
  public void onToolCall(ToolCall call) {
    String id = turnId;
    if (id != null) {
      notifier.notify("turn.toolCall", mapper.toTurnToolCall(id, call));
    }
  }

  @Override
  public void onToolResult(ToolResult result) {
    String id = turnId;
    if (id != null) {
      notifier.notify("turn.toolResult", mapper.toTurnToolResult(id, result));
    }
  }

  @Override
  public void onComplete(TurnResult result) {
    String id = turnId;
    if (id == null) {
      log.warn("Turn completed outside of an RPC turn");
      return;
    }
    completion = mapper.toTurnComplete(id, result);
  }

  @Override
  public void onCompaction(CompactionResult result) {
    notifier.notify("session.compacted", mapper.toCompaction(result));
  }

  @Override
  public void onMemoryChanged(MemoryChangeResult change) {
    notifier.notify("memory.changed", mapper.toMemoryChanged(change));
  }

  @Override
  public void onKnowledgeProgress(KnowledgeProgressResult progress) {
    notifier.notify("knowledge.progress", mapper.toKnowledgeProgress(progress));
  }

  @Override
  public void onWarning(String message) {
    notifier.log(RpcNotifier.WARN, message);
  }

  @Override
  public boolean opensChats() {
    return true;
  }
}
