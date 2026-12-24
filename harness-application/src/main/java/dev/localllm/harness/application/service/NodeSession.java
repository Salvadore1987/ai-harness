package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.SessionInfo;
import dev.localllm.harness.application.port.out.ConversationPort;
import dev.localllm.harness.application.port.out.KnowledgeSettingsPort;
import dev.localllm.harness.application.port.out.SessionCatalogPort;
import dev.localllm.harness.application.port.out.SessionSettingsPort;

/**
 * Session of one visit of a workflow node, kept in memory only: the chats and their list never
 * see it. It holds a single session, so the session ids of the calls are not looked at. Agent
 * engines append to the history from several threads.
 */
class NodeSession implements ConversationPort, SessionCatalogPort, SessionSettingsPort,
    KnowledgeSettingsPort {

  private final List<ChatMessage> messages = new ArrayList<>();
  private volatile @Nullable SessionInfo info;

  @Override
  public synchronized void append(SessionId sessionId, ChatMessage message) {
    messages.add(message);
  }

  @Override
  public synchronized List<ChatMessage> history(SessionId sessionId) {
    return List.copyOf(messages);
  }

  @Override
  public synchronized void clear(SessionId sessionId) {
    messages.clear();
  }

  @Override
  public synchronized void compact(SessionId sessionId, String summary, int keepLastMessages) {
    messages.subList(0, messages.size() - keepLastMessages).clear();
    if (!summary.isEmpty()) {
      messages.addFirst(new ChatMessage(Role.SYSTEM, summary));
    }
  }

  @Override
  public void recordThinking(SessionId sessionId, String thinking) {
    // The feed of the run gets it through the output of the turn.
  }

  @Override
  public void register(SessionInfo session) {
    info = session;
  }

  @Override
  public Optional<SessionInfo> find(SessionId sessionId) {
    return Optional.ofNullable(info);
  }

  @Override
  public List<SessionInfo> list(Path workingDirectory) {
    return List.of();
  }

  @Override
  public void delete(SessionId sessionId) {
    info = null;
  }

  @Override
  public Optional<Boolean> memoryEnabled(SessionId sessionId) {
    return Optional.empty();
  }

  @Override
  public void saveMemoryEnabled(SessionId sessionId, boolean enabled) {
    // A node has no switches.
  }

  @Override
  public Optional<Boolean> agentAutostart(SessionId sessionId) {
    return Optional.empty();
  }

  @Override
  public void saveAgentAutostart(SessionId sessionId, boolean enabled) {
    // A node has no switches.
  }

  @Override
  public Optional<Boolean> knowledgeEnabled(SessionId sessionId) {
    return Optional.empty();
  }

  @Override
  public void saveKnowledgeEnabled(SessionId sessionId, boolean enabled) {
    // A node has no switches.
  }
}
