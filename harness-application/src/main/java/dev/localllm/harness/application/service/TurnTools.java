package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import dev.localllm.harness.application.model.PromptMode;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.port.in.ForgetModelMemoryUseCase;
import dev.localllm.harness.application.port.in.LoadSkillQuery;
import dev.localllm.harness.application.port.in.SaveModelMemoryUseCase;
import dev.localllm.harness.application.port.out.ToolExecutorPort;

/**
 * Chooses the tools a turn offers to the model.
 *
 * <p>{@code agent} gets every tool, but the memory tools only while the memory of the session is
 * on, and {@code skill} only when the session sees a skill. {@code chat} gets only the context
 * tools, and only when the model can call tools: the memory tools while the memory is on and
 * {@code skill} when there are skills. Without any of them the chat turn is streamed without
 * tools.
 */
public class TurnTools {

  /** Tools that change the long-term memory. */
  public static final Set<String> MEMORY_TOOLS =
      Set.of(SaveModelMemoryUseCase.TOOL_NAME, ForgetModelMemoryUseCase.TOOL_NAME);

  private final ToolExecutorPort toolExecutorPort;
  private final SkillCatalog skillCatalog;

  /**
   * Creates the selection.
   *
   * @param toolExecutorPort all registered tools
   * @param skillCatalog skills of a session
   */
  public TurnTools(ToolExecutorPort toolExecutorPort, SkillCatalog skillCatalog) {
    this.toolExecutorPort = toolExecutorPort;
    this.skillCatalog = skillCatalog;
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
   * Selects the tools of a turn.
   *
   * @param mode mode of the turn
   * @param workingDirectory directory of the session, tells which skills it sees
   * @param memoryEnabled memory switch of the session
   * @param toolsSupported whether the model can call tools
   * @return tools in registration order; empty if the turn is answered without tools
   */
  public List<ToolSpec> select(PromptMode mode, Path workingDirectory, boolean memoryEnabled,
      boolean toolsSupported) {
    if (!toolsSupported) {
      return List.of();
    }
    boolean memory = offersMemoryTools(memoryEnabled, true);
    boolean skills = !skillCatalog.visible(workingDirectory).isEmpty();
    if (mode == PromptMode.CHAT && !memory && !skills) {
      return List.of();
    }
    return toolExecutorPort.available().stream()
        .filter(tool -> offers(tool.name(), mode, memory, skills))
        .toList();
  }

  private static boolean offers(String name, PromptMode mode, boolean memory, boolean skills) {
    if (MEMORY_TOOLS.contains(name)) {
      return memory;
    }
    if (LoadSkillQuery.TOOL_NAME.equals(name)) {
      return skills;
    }
    return mode == PromptMode.AGENT;
  }
}
