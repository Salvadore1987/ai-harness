package dev.localllm.harness.adapter.claudecode;

import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.dto.result.CompactionResult;
import dev.localllm.harness.application.dto.result.MemoryChangeResult;
import dev.localllm.harness.application.dto.result.TurnResult;
import dev.localllm.harness.application.model.AgentEngineRequest;
import dev.localllm.harness.application.model.ChatChunk;
import dev.localllm.harness.application.model.ChatCompletion;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.ChatRequest;
import dev.localllm.harness.application.model.PromptMode;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.port.out.AgentEnginePort;
import dev.localllm.harness.application.port.out.ToolGateway;
import dev.localllm.harness.application.port.out.TurnOutputPort;

/**
 * A single model request of the harness, such as the check of a provider, answered by a chat
 * turn of Claude Code in a session of its own that is closed afterwards.
 *
 * <p>The turns of a session never come here: the harness hands them to the agent engine. The
 * system messages become the system prompt; a history of more than one message is sent as one
 * transcript, since a new Claude Code session has no history of its own.
 */
final class ClaudeCodeChatAdapter {

  private static final ToolGateway NO_TOOLS = new ToolGateway() {
    @Override
    public List<ToolSpec> tools() {
      return List.of();
    }

    @Override
    public ToolResult call(ToolCall call) {
      return ToolResult.rejected(call, "a chat turn has no tools");
    }
  };

  private final AgentEnginePort engine;
  private final Path workingDirectory;
  private volatile @Nullable SessionId active;

  /**
   * Creates the adapter.
   *
   * @param engine engine of the provider
   * @param workingDirectory directory of the {@code claude} process
   */
  ClaudeCodeChatAdapter(AgentEnginePort engine, Path workingDirectory) {
    this.engine = engine;
    this.workingDirectory = workingDirectory;
  }

  /**
   * Answers a request.
   *
   * @param request model, history and thinking flag; tools are not offered
   * @param chunkConsumer receives the thinking and answer fragments
   * @return the answer
   */
  ChatCompletion stream(ChatRequest request, Consumer<ChatChunk> chunkConsumer) {
    SessionId session = SessionId.newId();
    active = session;
    try {
      return engine.runTurn(new AgentEngineRequest(session, workingDirectory,
          request.provider(), request.model(), PromptMode.CHAT, request.thinkingEnabled(),
          systemPrompt(request.messages()), text(request.messages()), null),
          NO_TOOLS, new ChunkOutput(chunkConsumer));
    } finally {
      active = null;
      engine.close(session);
    }
  }

  /**
   * Cancels the running request, if any.
   */
  void cancelActive() {
    SessionId session = active;
    if (session != null) {
      engine.cancel(session);
    }
  }

  private static String systemPrompt(List<ChatMessage> messages) {
    return messages.stream().filter(message -> message.role() == Role.SYSTEM)
        .map(ChatMessage::content)
        .collect(Collectors.joining("\n\n"));
  }

  private static String text(List<ChatMessage> messages) {
    List<ChatMessage> conversation = messages.stream()
        .filter(message -> message.role() != Role.SYSTEM)
        .toList();
    if (conversation.size() == 1) {
      return conversation.getFirst().content();
    }
    return conversation.stream()
        .map(message -> label(message.role()) + ":\n" + message.content())
        .collect(Collectors.joining("\n\n"));
  }

  private static String label(Role role) {
    return switch (role) {
      case USER -> "User";
      case ASSISTANT -> "Assistant";
      case TOOL_RESULT -> "Tool result";
      case SYSTEM -> "System";
    };
  }

  /** Passes the thinking and the answer on as chunks; a chat turn has nothing else. */
  private record ChunkOutput(Consumer<ChatChunk> consumer) implements TurnOutputPort {

    @Override
    public void onThinking(String text) {
      consumer.accept(new ChatChunk.Thinking(text));
    }

    @Override
    public void onContent(String text) {
      consumer.accept(new ChatChunk.Content(text));
    }

    @Override
    public void onToolCall(ToolCall call) {
      // A chat turn calls no tools.
    }

    @Override
    public void onToolResult(ToolResult result) {
      // A chat turn calls no tools.
    }

    @Override
    public void onComplete(TurnResult result) {
      // The caller gets the completion.
    }

    @Override
    public void onCompaction(CompactionResult result) {
      // Not part of a single request.
    }

    @Override
    public void onMemoryChanged(MemoryChangeResult change) {
      // A chat turn changes no memory.
    }
  }
}
