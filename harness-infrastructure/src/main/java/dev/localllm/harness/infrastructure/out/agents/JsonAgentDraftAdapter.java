package dev.localllm.harness.infrastructure.out.agents;

import java.nio.file.Path;
import java.util.Optional;

import org.springframework.stereotype.Component;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import dev.localllm.harness.application.dto.command.CreateAgentCommand;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.port.out.AgentDraftPort;
import dev.localllm.harness.infrastructure.out.agents.dto.NewAgentArguments;
import dev.localllm.harness.infrastructure.out.agents.mapper.AgentFileMapper;

/**
 * Reads the JSON arguments of {@code agent_create} into the same types as the tool does.
 */
@Component
public class JsonAgentDraftAdapter implements AgentDraftPort {

  private static final JsonMapper JSON = JsonMapper.shared();

  private final AgentFileMapper mapper;

  /**
   * Creates the adapter.
   *
   * @param mapper builds the command
   */
  public JsonAgentDraftAdapter(AgentFileMapper mapper) {
    this.mapper = mapper;
  }

  @Override
  public Optional<CreateAgentCommand> read(ToolCall call, Path workingDirectory) {
    try {
      JsonNode arguments = JSON.readTree(call.argumentsJson());
      JsonNode scope = arguments.path("scope");
      JsonNode definition = arguments.path("definition");
      return definition.isObject()
          ? Optional.of(mapper.toCreateCommand(scope.isValueNode() && !scope.isNull()
                  ? scope.asString() : null,
              JSON.treeToValue(definition, NewAgentArguments.class), workingDirectory))
          : Optional.empty();
    } catch (JacksonException | IllegalArgumentException e) {
      return Optional.empty();
    }
  }
}
