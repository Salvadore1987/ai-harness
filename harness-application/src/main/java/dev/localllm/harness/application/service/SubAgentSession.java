package dev.localllm.harness.application.service;

import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.SessionInfo;
import dev.localllm.harness.application.model.TranscriptEntry;
import dev.localllm.harness.application.port.out.SubAgentRecordPort;

/**
 * Session of an agent the chat called: what happens in it is also recorded for the chat.
 */
class SubAgentSession extends NodeSession {

  private final SubAgentRecordPort recordPort;
  private final SessionId chat;
  private final String callId;

  /**
   * Creates the session.
   *
   * @param recordPort stores the record
   * @param chat chat whose turn runs the agent
   * @param callId id of the {@code agent_run} call
   */
  SubAgentSession(SubAgentRecordPort recordPort, SessionId chat, String callId) {
    this.recordPort = recordPort;
    this.chat = chat;
    this.callId = callId;
  }

  @Override
  public void register(SessionInfo session) {
    super.register(session);
    recordPort.start(chat, callId, session);
  }

  @Override
  public synchronized void append(SessionId sessionId, ChatMessage message) {
    super.append(sessionId, message);
    recordPort.append(chat, sessionId, new TranscriptEntry.Message(message));
  }

  @Override
  public synchronized void compact(SessionId sessionId, String summary, int keepLastMessages) {
    super.compact(sessionId, summary, keepLastMessages);
    recordPort.append(chat, sessionId, new TranscriptEntry.Compaction(summary));
  }

  @Override
  public void recordThinking(SessionId sessionId, String thinking) {
    recordPort.append(chat, sessionId, new TranscriptEntry.Thinking(thinking));
  }
}
