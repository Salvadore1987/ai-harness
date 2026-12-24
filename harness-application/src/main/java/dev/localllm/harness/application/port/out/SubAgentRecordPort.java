package dev.localllm.harness.application.port.out;

import java.util.List;

import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.SessionInfo;
import dev.localllm.harness.application.model.TranscriptEntry;

/**
 * Records of the agents a chat ran. They belong to the chat: no list shows them, and
 * {@link SessionCatalogPort#delete} of the chat deletes them too.
 */
public interface SubAgentRecordPort {

  /**
   * Starts the record of an agent.
   *
   * @param chat chat whose turn runs the agent, also when another agent called it
   * @param callId id of the {@code agent_run} call
   * @param agent session of the agent
   */
  void start(SessionId chat, String callId, SessionInfo agent);

  /**
   * Adds to a started record; reasoning is stored only when configured to.
   *
   * @param chat chat of the record
   * @param agent session of the agent
   * @param entry what happened
   */
  void append(SessionId chat, SessionId agent, TranscriptEntry entry);

  /**
   * Reads the record of a call.
   *
   * @param chat chat of the record
   * @param callId id of the {@code agent_run} call; the latest record if several have it
   * @return entries as {@link SessionTranscriptPort#read} returns them; empty if there is no
   *     record or it cannot be read
   */
  List<TranscriptEntry> read(SessionId chat, String callId);
}
