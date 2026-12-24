package dev.localllm.harness.infrastructure.out.tools;

import org.jspecify.annotations.Nullable;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.model.AgentFile;
import dev.localllm.harness.application.port.in.CreateAgentUseCase;
import dev.localllm.harness.infrastructure.out.agents.dto.NewAgentArguments;
import dev.localllm.harness.infrastructure.out.agents.mapper.AgentFileMapper;

/**
 * {@code agent_create}: the model describes a new agent. The user is always asked before the call
 * runs, with the complete text of the file.
 */
@Component
public class AgentTools {

  private final CreateAgentUseCase createAgentUseCase;
  private final AgentFileMapper mapper;

  /**
   * Creates the tool.
   *
   * @param createAgentUseCase writes the agent
   * @param mapper builds the command from the tool arguments
   */
  public AgentTools(CreateAgentUseCase createAgentUseCase, AgentFileMapper mapper) {
    this.createAgentUseCase = createAgentUseCase;
    this.mapper = mapper;
  }

  /**
   * Creates an agent the user has consented to.
   *
   * @param scope {@code project} or {@code global}
   * @param definition the agent
   * @param context tool context with the working directory
   * @return where the agent is, for the model
   */
  @Tool(name = CreateAgentUseCase.TOOL_NAME, resultConverter = PlainTextResultConverter.class,
      description = """
      Create a new agent: a named role with its own model that can be run on tasks later. Call it \
      only when the user asks to create an agent. The user sees the file and decides. Existing \
      agents cannot be changed or deleted.""")
  public String create(
      @ToolParam(required = false, description = "project (default): only for this project; "
          + "global: for every project and for chats without one") @Nullable String scope,
      @ToolParam(description = "The agent") NewAgentArguments definition,
      ToolContext context) {
    AgentFile file = createAgentUseCase.execute(
        mapper.toCreateCommand(scope, definition, ToolContexts.workingDirectory(context)));
    return "Created " + file.file() + ". The agent can be run from the next message of the user.";
  }
}
