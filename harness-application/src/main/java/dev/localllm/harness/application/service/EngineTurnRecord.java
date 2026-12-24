package dev.localllm.harness.application.service;

import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.ToolTurn;
import dev.localllm.harness.application.port.out.ConversationPort;

/**
 * History of one engine turn: registers the session and stores the user message on the first
 * call or when the turn ends, whichever comes first, so that a turn that failed before doing
 * anything leaves the history unchanged.
 */
class EngineTurnRecord {

  private final ToolTurn turn;
  private final ConversationPort conversationPort;
  private final SessionRegistrar sessionRegistrar;
  private boolean started;

  /**
   * Creates the record of one turn.
   *
   * @param turn the turn
   * @param conversationPort history storage
   * @param sessionRegistrar stores the session metadata on its first turn
   */
  EngineTurnRecord(ToolTurn turn, ConversationPort conversationPort,
      SessionRegistrar sessionRegistrar) {
    this.turn = turn;
    this.conversationPort = conversationPort;
    this.sessionRegistrar = sessionRegistrar;
  }

  /**
   * Stores the user message unless it is stored already.
   */
  synchronized void start() {
    if (started) {
      return;
    }
    started = true;
    sessionRegistrar.registerIfNew(turn.sessionId(), turn.workingDirectory(), turn.provider(),
        turn.model(), turn.text(), turn.memoryEnabled(), turn.knowledgeEnabled(),
        turn.agentAutostart());
    conversationPort.append(turn.sessionId(), new ChatMessage(Role.USER, turn.text()));
  }

  /**
   * Appends messages after the user message, next to each other.
   *
   * @param messages messages in order
   */
  synchronized void append(ChatMessage... messages) {
    start();
    for (ChatMessage message : messages) {
      conversationPort.append(turn.sessionId(), message);
    }
  }
}
