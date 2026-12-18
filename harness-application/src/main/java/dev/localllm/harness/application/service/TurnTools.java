package dev.localllm.harness.application.service;

import java.util.List;
import java.util.Set;

import dev.localllm.harness.application.model.PromptMode;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.port.in.ForgetModelMemoryUseCase;
import dev.localllm.harness.application.port.in.SaveModelMemoryUseCase;
import dev.localllm.harness.application.port.out.ToolExecutorPort;

/**
 * Chooses the tools a turn offers to the model.
 *
 * <p>{@code agent} gets every tool, but the memory tools only while the memory of the session is
 * on. {@code chat} gets only the context tools: the memory tools while the memory is on and the
 * model can call tools; without them the chat turn is streamed without tools.
 */
public class TurnTools {

  /** Tools that change the long-term memory. */
  public static final Set<String> MEMORY_TOOLS =
      Set.of(SaveModelMemoryUseCase.TOOL_NAME, ForgetModelMemoryUseCase.TOOL_NAME);

  private final ToolExecutorPort toolExecutorPort;

  /**
   * Creates the selection.
   *
   * @param toolExecutorPort all registered tools
   */
  public TurnTools(ToolExecutorPort toolExecutorPort) {
    this.toolExecutorPort = toolExecutorPort;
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
   * Selects the tools of a turn.
   *
   * @param mode mode of the turn
   * @param memoryEnabled memory switch of the session
   * @param toolsSupported whether the model can call tools
   * @return tools in registration order; empty if the turn is answered without tools
   */
  public List<ToolSpec> select(PromptMode mode, boolean memoryEnabled, boolean toolsSupported) {
    boolean memory = offersMemoryTools(memoryEnabled, toolsSupported);
    if (mode == PromptMode.CHAT && !memory) {
      return List.of();
    }
    return toolExecutorPort.available().stream()
        .filter(tool -> MEMORY_TOOLS.contains(tool.name())
            ? memory : mode == PromptMode.AGENT)
        .toList();
  }
}
