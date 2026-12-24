package dev.localllm.harness.infrastructure.in.cli;

import java.util.List;
import java.util.concurrent.Callable;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;

import dev.localllm.harness.infrastructure.in.shared.HarnessSubcommand;

/**
 * {@code harness agents}: the agents of the directory; without a subcommand it lists them.
 */
@Component
@Order(7)
@Command(
    name = "agents",
    mixinStandardHelpOptions = true,
    description = "Agents for the chat and workflows: list, add, edit, remove, validate, "
        + "export, import, doc.")
public class AgentsCommand implements Callable<Integer>, HarnessSubcommand {

  /** Holds {@code --cwd}: picocli sets it here, the subcommands read it. */
  @Mixin
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"})
  private final AgentsDirectory directory;

  private final AgentsListCommand list;
  private final AgentsAddCommand add;
  private final AgentsEditCommand edit;
  private final AgentsRemoveCommand remove;
  private final AgentsValidateCommand validate;
  private final AgentsExportCommand export;
  private final AgentsImportCommand importCommand;
  private final AgentsDocCommand doc;

  /**
   * Creates the command.
   *
   * @param directory directory the subcommands work with, set by {@code --cwd}
   * @param list lists the agents
   * @param add creates an agent
   * @param edit changes an agent
   * @param remove deletes an agent
   * @param validate checks the agents
   * @param export writes an agent to a file
   * @param importCommand creates an agent from a file
   * @param doc describes the agents in one document
   */
  public AgentsCommand(AgentsDirectory directory, AgentsListCommand list, AgentsAddCommand add,
      AgentsEditCommand edit, AgentsRemoveCommand remove, AgentsValidateCommand validate,
      AgentsExportCommand export, AgentsImportCommand importCommand, AgentsDocCommand doc) {
    this.directory = directory;
    this.list = list;
    this.add = add;
    this.edit = edit;
    this.remove = remove;
    this.validate = validate;
    this.export = export;
    this.importCommand = importCommand;
    this.doc = doc;
  }

  @Override
  public List<Object> subcommands() {
    return List.of(list, add, edit, remove, validate, export, importCommand, doc);
  }

  @Override
  public Integer call() {
    return list.call();
  }
}
