package dev.localllm.harness.infrastructure.in.cli;

import java.util.concurrent.Callable;

import org.springframework.stereotype.Component;
import picocli.CommandLine.Command;
import picocli.CommandLine.ExitCode;
import picocli.CommandLine.Mixin;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

import dev.localllm.harness.application.dto.result.SavedAgentResult;
import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.AgentName;
import dev.localllm.harness.application.model.WorkflowScope;
import dev.localllm.harness.application.port.in.SaveAgentUseCase;
import dev.localllm.harness.infrastructure.in.cli.mapper.AgentCliMapper;

/**
 * {@code harness agents add <name>}: creates an agent. The description, the provider and the model
 * are asked for on an interactive terminal if the options leave them out.
 */
@Component
@Command(
    name = "add",
    mixinStandardHelpOptions = true,
    description = "Create an agent; asks for the description, provider and model left out.")
public class AgentsAddCommand implements Callable<Integer> {

  @Parameters(index = "0", paramLabel = "NAME", description = "Agent name.")
  private String name = "";

  @Option(names = "--scope", paramLabel = "SCOPE", converter = WorkflowScopeConverter.class,
      description = "project or global; project by default.")
  private WorkflowScope scope = WorkflowScope.PROJECT;

  @Mixin
  private AgentOptions options = new AgentOptions();

  private final SaveAgentUseCase saveAgentUseCase;
  private final AgentCliMapper mapper;
  private final ConsolePrompt prompt;
  private final AgentPrinter printer;
  private final AgentsDirectory directory;

  /**
   * Creates the command.
   *
   * @param saveAgentUseCase writes the agent
   * @param mapper builds the commands and queries
   * @param prompt asks the person at the terminal
   * @param printer prints the result
   * @param directory directory whose agents are used
   */
  public AgentsAddCommand(SaveAgentUseCase saveAgentUseCase,
      AgentCliMapper mapper,
      ConsolePrompt prompt,
      AgentPrinter printer,
      AgentsDirectory directory) {
    this.saveAgentUseCase = saveAgentUseCase;
    this.mapper = mapper;
    this.prompt = prompt;
    this.printer = printer;
    this.directory = directory;
  }

  @Override
  public Integer call() {
    AgentName agentName = new AgentName(name);
    String role = AgentRoles.read(options.getPromptFile());
    if (!complete()) {
      printer.println("Укажите --description, --provider и --model: "
          + "без терминала спросить их нельзя");
      return ExitCode.USAGE;
    }
    AgentDefinition agent = mapper.toChangedDefinition(
        mapper.toEmptyDefinition(agentName.value()), options, role);
    SavedAgentResult saved = saveAgentUseCase.execute(
        mapper.toSaveCommand(agent, scope, directory.path(), null));
    printer.println("Агент " + name + " создан");
    printer.printProblems(name, scope, null, saved.problems());
    if (agent.systemPrompt().isBlank()) {
      printer.println("Роль не задана: harness agents edit " + name + " --prompt-file <файл>");
    }
    return ExitCode.OK;
  }

  private boolean complete() {
    if (options.getDescription() == null && prompt.interactive()) {
      options.setDescription(ask("Описание (когда звать агента): "));
    }
    if (options.getProvider() == null && prompt.interactive()) {
      options.setProvider(ask("Провайдер (список: harness providers): "));
    }
    if (options.getModel() == null && prompt.interactive()) {
      options.setModel(ask("Модель: "));
    }
    return options.getDescription() != null && options.getProvider() != null
        && options.getModel() != null;
  }

  private String ask(String question) {
    String answer = prompt.ask(question);
    if (answer.isEmpty()) {
      throw new InputCancelledException();
    }
    return answer;
  }
}
