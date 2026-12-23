package dev.localllm.harness.infrastructure.in.cli;

import java.util.concurrent.Callable;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import picocli.CommandLine.Command;
import picocli.CommandLine.ExitCode;
import picocli.CommandLine.Mixin;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

import dev.localllm.harness.application.dto.result.AgentResult;
import dev.localllm.harness.application.dto.result.SavedAgentResult;
import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.WorkflowScope;
import dev.localllm.harness.application.port.in.GetAgentQuery;
import dev.localllm.harness.application.port.in.SaveAgentUseCase;
import dev.localllm.harness.infrastructure.in.cli.mapper.AgentCliMapper;

/**
 * {@code harness agents edit <name>}: changes the fields given in the options and keeps the
 * others.
 */
@Component
@Command(
    name = "edit",
    mixinStandardHelpOptions = true,
    description = "Change an agent; options left out keep their values.")
public class AgentsEditCommand implements Callable<Integer> {

  @Parameters(index = "0", paramLabel = "NAME", description = "Agent name.")
  private String name = "";

  @Option(names = "--scope", paramLabel = "SCOPE", converter = WorkflowScopeConverter.class,
      description = "project or global; by default the project agent, then the global one.")
  private @Nullable WorkflowScope scope;

  @Mixin
  private AgentOptions options = new AgentOptions();

  private final GetAgentQuery getAgentQuery;
  private final SaveAgentUseCase saveAgentUseCase;
  private final AgentCliMapper mapper;
  private final AgentPrinter printer;
  private final AgentsDirectory directory;

  /**
   * Creates the command.
   *
   * @param getAgentQuery reads the agent
   * @param saveAgentUseCase writes the agent
   * @param mapper builds the commands and queries
   * @param printer prints the result
   * @param directory directory whose agents are used
   */
  public AgentsEditCommand(GetAgentQuery getAgentQuery,
      SaveAgentUseCase saveAgentUseCase,
      AgentCliMapper mapper,
      AgentPrinter printer,
      AgentsDirectory directory) {
    this.getAgentQuery = getAgentQuery;
    this.saveAgentUseCase = saveAgentUseCase;
    this.mapper = mapper;
    this.printer = printer;
    this.directory = directory;
  }

  @Override
  public Integer call() {
    AgentResult agent = getAgentQuery.execute(
        mapper.toGetCriteria(name, scope, directory.path()));
    AgentDefinition definition = agent.definition();
    if (definition == null) {
      printer.printProblems(name, agent.scope(), agent.error(), agent.problems());
      return ExitCode.SOFTWARE;
    }
    String role = AgentRoles.read(options.getPromptFile());
    SavedAgentResult saved = saveAgentUseCase.execute(mapper.toSaveCommand(
        mapper.toChangedDefinition(definition, options, role), agent.scope(), directory.path(),
        agent.revision()));
    printer.println("Агент " + name + " изменён");
    printer.printProblems(name, agent.scope(), null, saved.problems());
    return ExitCode.OK;
  }
}
