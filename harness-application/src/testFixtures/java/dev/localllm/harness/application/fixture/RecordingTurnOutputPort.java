package dev.localllm.harness.application.fixture;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import dev.localllm.harness.application.dto.result.CompactionResult;
import dev.localllm.harness.application.dto.result.KnowledgeProgressResult;
import dev.localllm.harness.application.dto.result.MemoryChangeResult;
import dev.localllm.harness.application.dto.result.TurnResult;
import dev.localllm.harness.application.model.SubAgentCall;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.port.out.TurnOutputPort;

/**
 * Records everything presented to the user.
 */
public final class RecordingTurnOutputPort implements TurnOutputPort {

  private final List<String> warnings = new ArrayList<>();
  private boolean opensChats;
  private final Map<SubAgentCall, RecordingTurnOutputPort> subAgents = new LinkedHashMap<>();
  private final List<String> thinking = new ArrayList<>();
  private final List<String> content = new ArrayList<>();
  private final List<TurnResult> results = new ArrayList<>();
  private final List<CompactionResult> compactions = new ArrayList<>();
  private final List<ToolCall> toolCalls = new ArrayList<>();
  private final List<ToolResult> toolResults = new ArrayList<>();
  private final List<MemoryChangeResult> memoryChanges = new ArrayList<>();
  private final List<KnowledgeProgressResult> knowledgeProgress = new ArrayList<>();

  @Override
  public void onThinking(String text) {
    thinking.add(text);
  }

  @Override
  public void onContent(String text) {
    content.add(text);
  }

  @Override
  public void onToolCall(ToolCall call) {
    toolCalls.add(call);
  }

  @Override
  public void onToolResult(ToolResult result) {
    toolResults.add(result);
  }

  @Override
  public void onComplete(TurnResult result) {
    results.add(result);
  }

  @Override
  public void onCompaction(CompactionResult result) {
    compactions.add(result);
  }

  @Override
  public void onMemoryChanged(MemoryChangeResult change) {
    memoryChanges.add(change);
  }

  @Override
  public Optional<TurnOutputPort> subAgent(SubAgentCall agent) {
    return Optional.of(
        subAgents.computeIfAbsent(agent, call -> new RecordingTurnOutputPort()));
  }

  /**
   * Presentations of the agents the model called.
   *
   * @return what each of them did
   */
  public Map<SubAgentCall, RecordingTurnOutputPort> subAgents() {
    return Map.copyOf(subAgents);
  }

  /**
   * Makes the client open the chats the model asks for.
   *
   * @return this fake
   */
  public RecordingTurnOutputPort openingChats() {
    opensChats = true;
    return this;
  }

  @Override
  public boolean opensChats() {
    return opensChats;
  }

  @Override
  public void onKnowledgeProgress(KnowledgeProgressResult progress) {
    knowledgeProgress.add(progress);
  }

  /**
   * Indexing progress reported so far.
   *
   * @return progress in order
   */
  public List<KnowledgeProgressResult> knowledgeProgress() {
    return List.copyOf(knowledgeProgress);
  }

  /**
   * Memory changes made by the model so far.
   *
   * @return changes in order
   */
  public List<MemoryChangeResult> memoryChanges() {
    return List.copyOf(memoryChanges);
  }

  /**
   * Automatic compactions presented so far.
   *
   * @return compaction results
   */
  public List<CompactionResult> compactions() {
    return List.copyOf(compactions);
  }

  /**
   * Reasoning fragments presented so far.
   *
   * @return thinking fragments
   */
  public List<String> thinking() {
    return List.copyOf(thinking);
  }

  /**
   * Answer fragments presented so far.
   *
   * @return content fragments
   */
  public List<String> content() {
    return List.copyOf(content);
  }

  /**
   * Finished turns presented so far.
   *
   * @return turn results
   */
  public List<TurnResult> results() {
    return List.copyOf(results);
  }

  /**
   * Tool calls presented so far.
   *
   * @return tool calls
   */
  public List<ToolCall> toolCalls() {
    return List.copyOf(toolCalls);
  }

  /**
   * Tool results presented so far.
   *
   * @return tool results
   */
  public List<ToolResult> toolResults() {
    return List.copyOf(toolResults);
  }

  @Override
  public void onWarning(String message) {
    warnings.add(message);
  }

  /**
   * Problems shown to the user, in order.
   *
   * @return the messages
   */
  public List<String> warnings() {
    return List.copyOf(warnings);
  }
}
