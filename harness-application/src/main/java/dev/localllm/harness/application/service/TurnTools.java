package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.PermissionMode;
import dev.localllm.harness.application.model.PromptContext;
import dev.localllm.harness.application.model.PromptMode;
import dev.localllm.harness.application.model.ToolSource;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.model.ToolTurn;
import dev.localllm.harness.application.port.in.CreateAgentUseCase;
import dev.localllm.harness.application.port.in.ForgetModelMemoryUseCase;
import dev.localllm.harness.application.port.in.LoadSkillQuery;
import dev.localllm.harness.application.port.in.SaveAnswerUseCase;
import dev.localllm.harness.application.port.in.SaveModelMemoryUseCase;
import dev.localllm.harness.application.port.in.SearchKnowledgeQuery;
import dev.localllm.harness.application.port.out.ApprovalPort;
import dev.localllm.harness.application.port.out.ToolExecutorPort;
import dev.localllm.harness.application.port.out.TurnOutputPort;

/**
 * Chooses the tools a turn offers to the model.
 *
 * <p>{@code agent} gets every tool, but the memory tools only while the memory of the session is
 * on, {@code skill} only when the session sees a skill, {@code knowledge_search} only while the
 * knowledge base of the session is on and it sees an enabled collection, {@code chat_create}
 * only when the client opens chats, {@code present_plan} only in plan mode, and {@code agent_run}
 * only when the session has an agent it can use. {@code chat} gets only the context tools,
 * {@code agent_create} and {@code agent_run}, and only when the model can call tools; without
 * tools the turn is streamed. A chat turn of an agent engine gets the last two alone.
 */
public class TurnTools {

  /** Tools that change the long-term memory. */
  public static final Set<String> MEMORY_TOOLS =
      Set.of(SaveModelMemoryUseCase.TOOL_NAME, ForgetModelMemoryUseCase.TOOL_NAME);

  private final ToolExecutorPort toolExecutorPort;
  private final SkillCatalog skillCatalog;
  private final KnowledgeCatalog knowledgeCatalog;
  private final TurnOutputPort turnOutputPort;
  private final SubAgentTool subAgentTool;

  /**
   * Creates the selection.
   *
   * @param toolExecutorPort all registered tools
   * @param skillCatalog skills of a session
   * @param knowledgeCatalog knowledge collections of a session
   * @param turnOutputPort tells whether the client opens new chats
   * @param subAgentTool describes the agents of a session
   */
  public TurnTools(ToolExecutorPort toolExecutorPort, SkillCatalog skillCatalog,
      KnowledgeCatalog knowledgeCatalog, TurnOutputPort turnOutputPort,
      SubAgentTool subAgentTool) {
    this.toolExecutorPort = toolExecutorPort;
    this.skillCatalog = skillCatalog;
    this.knowledgeCatalog = knowledgeCatalog;
    this.turnOutputPort = turnOutputPort;
    this.subAgentTool = subAgentTool;
  }

  /**
   * Tells whether a turn offers the memory tools, without asking the registry.
   *
   * @param memoryEnabled memory switch of the session
   * @param toolsSupported whether the model can call tools
   * @return whether {@code memory_save} and {@code memory_forget} are offered
   */
  public static boolean offersMemoryTools(boolean memoryEnabled, boolean toolsSupported) {
    return memoryEnabled && toolsSupported;
  }

  /**
   * Tells whether the selected tools include a memory tool.
   *
   * @param tools selected tools
   * @return whether the model can change the memory
   */
  public static boolean hasMemoryTools(List<ToolSpec> tools) {
    return tools.stream().anyMatch(tool -> MEMORY_TOOLS.contains(tool.name()));
  }

  /**
   * Tells whether the selected tools include {@code skill}.
   *
   * @param tools selected tools
   * @return whether the model can load a skill
   */
  public static boolean hasSkillTool(List<ToolSpec> tools) {
    return tools.stream().anyMatch(tool -> LoadSkillQuery.TOOL_NAME.equals(tool.name()));
  }

  /**
   * Tells whether the selected tools include {@code knowledge_search}.
   *
   * @param tools selected tools
   * @return whether the model can search the knowledge base
   */
  public static boolean hasKnowledgeTool(List<ToolSpec> tools) {
    return tools.stream().anyMatch(tool -> SearchKnowledgeQuery.TOOL_NAME.equals(tool.name()));
  }

  /**
   * Tells whether the selected tools include {@code present_plan}.
   *
   * @param tools selected tools
   * @return whether the turn started in plan mode
   */
  public static boolean hasPlanTool(List<ToolSpec> tools) {
    return tools.stream()
        .anyMatch(tool -> ApprovalPort.PRESENT_PLAN_TOOL.equals(tool.name()));
  }

  /**
   * Tells what the system prompt of a turn with tools depends on.
   *
   * @param turn the turn
   * @param tools selected tools
   * @param memoryQuery question that picks the memory entries, {@code null} to keep the newest
   * @return the context of the prompt
   */
  static PromptContext promptContext(ToolTurn turn, List<ToolSpec> tools,
      @Nullable String memoryQuery) {
    // An agent has its own memory or none, whatever the switch of the chat says.
    boolean memory = turn.profile() == null ? turn.memoryEnabled() : hasMemoryTools(tools);
    return new PromptContext(turn.mode(), turn.workingDirectory(), memory,
        hasMemoryTools(tools), hasSkillTool(tools), hasKnowledgeTool(tools), hasPlanTool(tools),
        tools.stream().anyMatch(tool -> SaveAnswerUseCase.TOOL_NAME.equals(tool.name())),
        null, memoryQuery, turn.profile(),
        turn.profile() != null && turn.permissionMode() == PermissionMode.PLAN);
  }

  /**
   * Selects the tools of a turn.
   *
   * @param mode mode of the turn
   * @param workingDirectory directory of the session, tells which skills and collections it sees
   * @param memoryEnabled memory switch of the session
   * @param knowledgeEnabled knowledge base switch of the session
   * @param toolsSupported whether the model can call tools
   * @param planning whether an agent turn starts in plan mode
   * @return tools in registration order, {@code agent_run} last; empty if the turn is
   *     answered without tools
   */
  public List<ToolSpec> select(PromptMode mode, Path workingDirectory, boolean memoryEnabled,
      boolean knowledgeEnabled, boolean toolsSupported, boolean planning) {
    if (!toolsSupported) {
      return List.of();
    }
    boolean memory = offersMemoryTools(memoryEnabled, true);
    boolean skills = !skillCatalog.visible(workingDirectory).isEmpty();
    boolean knowledge =
        knowledgeEnabled && !knowledgeCatalog.searchable(workingDirectory).isEmpty();
    boolean chats = turnOutputPort.opensChats();
    return Stream.concat(toolExecutorPort.available().stream()
        .filter(tool -> planning || !ApprovalPort.PRESENT_PLAN_TOOL.equals(tool.name()))
        .filter(tool -> createsAgent(tool)
            || offers(tool.name(), mode, memory, skills, knowledge, chats)),
        subAgentTool.spec(workingDirectory).stream()).toList();
  }

  /**
   * Selects the tools of a chat turn that an agent engine runs: {@code agent_create} and
   * {@code agent_run}.
   *
   * @param workingDirectory directory of the session, tells which agents it sees
   * @param toolsSupported whether the model can call tools
   * @return the tools, {@code agent_run} only if the session has an agent to run
   */
  public List<ToolSpec> selectForEngineChat(Path workingDirectory, boolean toolsSupported) {
    return toolsSupported
        ? Stream.concat(toolExecutorPort.available().stream().filter(TurnTools::createsAgent),
            subAgentTool.spec(workingDirectory).stream()).toList()
        : List.of();
  }

  /** A tool of an MCP server may have any name. */
  static boolean createsAgent(ToolSpec tool) {
    return tool.source() == ToolSource.BUILTIN
        && CreateAgentUseCase.TOOL_NAME.equals(tool.name());
  }

  private static boolean offers(String name, PromptMode mode, boolean memory, boolean skills,
      boolean knowledge, boolean chats) {
    if (MEMORY_TOOLS.contains(name)) {
      return memory;
    }
    if (LoadSkillQuery.TOOL_NAME.equals(name)) {
      return skills;
    }
    if (SearchKnowledgeQuery.TOOL_NAME.equals(name)) {
      return knowledge;
    }
    if (TurnOutputPort.CREATE_CHAT_TOOL.equals(name)) {
      return chats;
    }
    return mode == PromptMode.AGENT;
  }
}
