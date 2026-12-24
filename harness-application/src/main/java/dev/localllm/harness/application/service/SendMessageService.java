package dev.localllm.harness.application.service;

import java.util.List;

import dev.localllm.harness.application.dto.command.SendMessageCommand;
import dev.localllm.harness.application.dto.result.TurnResult;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.ChatChunk;
import dev.localllm.harness.application.model.ChatCompletion;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.ChatRequest;
import dev.localllm.harness.application.model.PromptContext;
import dev.localllm.harness.application.model.PromptMode;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.port.in.SendMessageUseCase;
import dev.localllm.harness.application.port.out.ChatModelPort;
import dev.localllm.harness.application.port.out.ConversationPort;
import dev.localllm.harness.application.port.out.TurnOutputPort;

/**
 * Runs one chat turn: streams the answer to the user and records the exchange in the history.
 *
 * <p>The user message is stored only after the model has answered, so a failed request leaves the
 * history unchanged. Reasoning is presented, offered to {@link ConversationPort#recordThinking}
 * and never added to the history. When the history reaches the compaction threshold after the
 * turn, it is compacted before the next request.
 *
 * <p>When the model can call tools and the session has something for them, the turn runs through
 * {@link ToolLoop} with the context tools of {@link TurnTools} only: the chat still never touches
 * files or commands. For a model without tools the knowledge base is searched for the message,
 * and the fragments go into the system prompt.
 *
 * <p>A provider that drives the agent loop itself gets the chat turn through
 * {@link AgentEngineTurn}, with {@code agent_create} and {@code agent_run} as its only
 * tools.
 */
public class SendMessageService implements SendMessageUseCase {

  private final ConversationPort conversationPort;
  private final SessionRegistrar sessionRegistrar;
  private final ChatModelPort chatModelPort;
  private final TurnOutputPort turnOutputPort;
  private final ConversationCompactor compactor;
  private final SystemPromptBuilder systemPromptBuilder;
  private final ToolLoop toolLoop;
  private final AgentEngineTurn engineTurn;
  private final TurnTools turnTools;
  private final TurnApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param conversationPort conversation history storage
   * @param sessionRegistrar stores the session metadata on the first turn
   * @param chatModelPort language model
   * @param turnOutputPort presentation of the streamed turn
   * @param compactor compacts the history when it gets too long
   * @param systemPromptBuilder puts the rules of the {@code INIT.md} files in front of the history
   * @param toolLoop runs the turn when the model gets the context tools
   * @param engineTurn runs the turn of a provider that drives the agent loop itself
   * @param turnTools selects the context tools
   * @param mapper converts outcomes into results
   */
  public SendMessageService(
      ConversationPort conversationPort,
      SessionRegistrar sessionRegistrar,
      ChatModelPort chatModelPort,
      TurnOutputPort turnOutputPort,
      ConversationCompactor compactor,
      SystemPromptBuilder systemPromptBuilder,
      ToolLoop toolLoop,
      AgentEngineTurn engineTurn,
      TurnTools turnTools,
      TurnApplicationMapper mapper) {
    this.conversationPort = conversationPort;
    this.sessionRegistrar = sessionRegistrar;
    this.chatModelPort = chatModelPort;
    this.turnOutputPort = turnOutputPort;
    this.compactor = compactor;
    this.systemPromptBuilder = systemPromptBuilder;
    this.toolLoop = toolLoop;
    this.engineTurn = engineTurn;
    this.turnTools = turnTools;
    this.mapper = mapper;
  }

  @Override
  public TurnResult execute(SendMessageCommand command) {
    if (engineTurn.drives(command.provider())) {
      return engineTurn.run(mapper.toToolTurn(command, PromptMode.CHAT),
          turnTools.selectForEngineChat(command.workingDirectory(), command.toolsSupported()));
    }
    List<ToolSpec> tools = turnTools.select(PromptMode.CHAT, command.workingDirectory(),
        command.memoryEnabled(), command.knowledgeEnabled(), command.toolsSupported(), false);
    if (!tools.isEmpty()) {
      return toolLoop.run(mapper.toToolTurn(command, PromptMode.CHAT), tools);
    }
    ChatMessage userMessage = new ChatMessage(Role.USER, command.text());
    List<ChatMessage> messages = systemPromptBuilder.requestMessages(
        new PromptContext(PromptMode.CHAT, command.workingDirectory(), command.memoryEnabled(),
            false, false, false, false, command.knowledgeEnabled() ? command.text() : null,
            command.text()),
        conversationPort.history(command.sessionId()));
    messages.add(userMessage);
    ChatRequest request = new ChatRequest(
        command.provider(), command.model(), messages, command.thinkingEnabled());
    StringBuilder thinking = new StringBuilder();

    ChatCompletion completion = chatModelPort.stream(request, chunk -> present(chunk, thinking));

    sessionRegistrar.registerIfNew(command.sessionId(), command.workingDirectory(),
        command.provider(), command.model(), command.text(), command.memoryEnabled(),
        command.knowledgeEnabled(), command.agentAutostart());
    conversationPort.append(command.sessionId(), userMessage);
    conversationPort.append(command.sessionId(), ChatMessage.assistant(
        completion.historyContent(), List.of(), completion.providerState()));
    if (!thinking.isEmpty()) {
      conversationPort.recordThinking(command.sessionId(), thinking.toString());
    }
    TurnResult result = mapper.toTurnResult(completion);
    turnOutputPort.onComplete(result);
    compactor.compactIfNeeded(command.sessionId(), command.provider(), command.model())
        .ifPresent(outcome -> turnOutputPort.onCompaction(mapper.toCompactionResult(outcome)));
    return result;
  }

  private void present(ChatChunk chunk, StringBuilder thinking) {
    switch (chunk) {
      case ChatChunk.Thinking reasoning -> {
        thinking.append(reasoning.text());
        turnOutputPort.onThinking(reasoning.text());
      }
      case ChatChunk.Content content -> turnOutputPort.onContent(content.text());
    }
  }
}
