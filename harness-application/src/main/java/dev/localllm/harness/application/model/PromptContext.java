package dev.localllm.harness.application.model;

import java.nio.file.Path;

import org.jspecify.annotations.Nullable;

/**
 * What the system prompt of a turn depends on.
 *
 * @param mode mode of the turn
 * @param workingDirectory directory of the session
 * @param memoryEnabled whether the long-term memory is used in this session
 * @param memoryTools whether the model gets {@code memory_save} and {@code memory_forget}
 * @param skillTool whether the model gets the {@code skill} tool when the session sees skills
 * @param knowledgeTool whether the model gets {@code knowledge_search} when the session sees
 *     collections
 * @param planTool whether the turn starts in plan mode and the model gets {@code present_plan}
 * @param saveAnswerTool whether an agent turn gets {@code save_answer}
 * @param knowledgeQuery question to search the knowledge base for before the turn, for a model
 *     that cannot call tools; {@code null} for no search
 * @param memoryQuery question that picks the memory entries when they do not all fit;
 *     {@code null} to keep the newest
 * @param profile what a workflow node or an agent works with, {@code null} for a turn of the user
 * @param agentPlanning whether the turn belongs to an agent in plan mode, which has no
 *     {@code present_plan}
 */
public record PromptContext(PromptMode mode, Path workingDirectory, boolean memoryEnabled,
    boolean memoryTools, boolean skillTool, boolean knowledgeTool, boolean planTool,
    boolean saveAnswerTool,
    @Nullable String knowledgeQuery, @Nullable String memoryQuery,
    @Nullable AgentProfile profile, boolean agentPlanning) {

  /**
   * A context of the chat, whose agent turns always get {@code save_answer}.
   *
   * @param mode mode of the turn
   * @param workingDirectory directory of the session
   * @param memoryEnabled whether the long-term memory is used in this session
   * @param memoryTools whether the model gets the memory tools
   * @param skillTool whether the model gets the {@code skill} tool
   * @param knowledgeTool whether the model gets {@code knowledge_search}
   * @param planTool whether the model gets {@code present_plan}
   * @param knowledgeQuery question to search the knowledge base for, {@code null} for no search
   * @param memoryQuery question that picks the memory entries, {@code null} to keep the newest
   */
  public PromptContext(PromptMode mode, Path workingDirectory, boolean memoryEnabled,
      boolean memoryTools, boolean skillTool, boolean knowledgeTool, boolean planTool,
      @Nullable String knowledgeQuery, @Nullable String memoryQuery) {
    this(mode, workingDirectory, memoryEnabled, memoryTools, skillTool, knowledgeTool, planTool,
        true, knowledgeQuery, memoryQuery, null, false);
  }

  /**
   * A context without the knowledge base and the question.
   *
   * @param mode mode of the turn
   * @param workingDirectory directory of the session
   * @param memoryEnabled whether the long-term memory is used in this session
   * @param memoryTools whether the model gets the memory tools
   * @param skillTool whether the model gets the {@code skill} tool
   */
  public PromptContext(PromptMode mode, Path workingDirectory, boolean memoryEnabled,
      boolean memoryTools, boolean skillTool) {
    this(mode, workingDirectory, memoryEnabled, memoryTools, skillTool, false, false, null, null);
  }

  /**
   * A context without tools and the knowledge base.
   *
   * @param mode mode of the turn
   * @param workingDirectory directory of the session
   * @param memoryEnabled whether the long-term memory is used in this session
   */
  public PromptContext(PromptMode mode, Path workingDirectory, boolean memoryEnabled) {
    this(mode, workingDirectory, memoryEnabled, false, false);
  }
}
