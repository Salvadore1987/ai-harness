package dev.localllm.harness.infrastructure.out.tools;

import java.util.Locale;

import org.jspecify.annotations.Nullable;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.dto.result.MemoryEntryResult;
import dev.localllm.harness.application.model.AgentMemory;
import dev.localllm.harness.application.port.in.ForgetModelMemoryUseCase;
import dev.localllm.harness.application.port.in.SaveModelMemoryUseCase;
import dev.localllm.harness.infrastructure.out.tools.mapper.MemoryToolMapper;

/**
 * {@code memory_save} and {@code memory_forget}: the model changes the long-term memory. The
 * turn offers them only while the memory of the session is on, or to an agent with its own memory,
 * which is all they reach then; they never touch project files.
 */
@Component
public class MemoryTools {

  private final SaveModelMemoryUseCase saveModelMemoryUseCase;
  private final ForgetModelMemoryUseCase forgetModelMemoryUseCase;
  private final MemoryToolMapper mapper;

  /**
   * Creates the tools.
   *
   * @param saveModelMemoryUseCase saves an entry
   * @param forgetModelMemoryUseCase removes an entry
   * @param mapper builds the commands from the tool arguments
   */
  public MemoryTools(SaveModelMemoryUseCase saveModelMemoryUseCase,
      ForgetModelMemoryUseCase forgetModelMemoryUseCase, MemoryToolMapper mapper) {
    this.saveModelMemoryUseCase = saveModelMemoryUseCase;
    this.forgetModelMemoryUseCase = forgetModelMemoryUseCase;
    this.mapper = mapper;
  }

  /**
   * Saves a fact for later conversations.
   *
   * @param text the fact, one short sentence
   * @param scope {@code global} or {@code project}; the file of an agent decides for its memory
   * @param context tool context with the working directory
   * @return id of the saved entry
   */
  @Tool(name = SaveModelMemoryUseCase.TOOL_NAME, resultConverter = PlainTextResultConverter.class,
      description = """
      Save a short fact to the long-term memory, which is shown to you in later conversations \
      with this user. Save lasting preferences and facts about the user or their work, not \
      the content of this conversation and never secrets.""")
  public String save(
      @ToolParam(description = "The fact, one short sentence, for example "
          + "\"The user prefers answers in Russian\"") String text,
      @ToolParam(required = false, description = "global (default): for every conversation; "
          + "project: only for conversations in this project") @Nullable String scope,
      ToolContext context) {
    AgentMemory own = ToolContexts.agentMemory(context);
    MemoryEntryResult entry = saveModelMemoryUseCase.execute(mapper.toAddMemoryCommand(
        own == null ? mapper.toMemoryScope(scope) : own.scope(),
        ToolContexts.workingDirectory(context), text, own == null ? null : own.agent()));
    return "Saved to " + entry.scope().name().toLowerCase(Locale.ROOT)
        + " memory with id " + entry.shortId();
  }

  /**
   * Removes an entry.
   *
   * @param id id of the entry
   * @param context tool context with the memory of an agent
   * @return what was removed
   */
  @Tool(name = ForgetModelMemoryUseCase.TOOL_NAME,
      resultConverter = PlainTextResultConverter.class, description = """
      Remove an entry from the long-term memory by the id shown in brackets in the Memory \
      section, when the entry is wrong or outdated or the user asks to forget it.""")
  public String forget(
      @ToolParam(description = "Id of the entry, for example 1a2b3c4d") String id,
      ToolContext context) {
    AgentMemory own = ToolContexts.agentMemory(context);
    MemoryEntryResult entry = forgetModelMemoryUseCase.execute(
        mapper.toForgetModelMemoryCommand(id, own == null ? null : own.agent()));
    return "Forgot " + entry.shortId() + ": " + entry.text();
  }
}
