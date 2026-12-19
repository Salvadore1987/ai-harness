package dev.localllm.harness.infrastructure.in.cli;

import java.util.List;
import java.util.concurrent.Callable;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import picocli.CommandLine.Command;

import dev.localllm.harness.infrastructure.in.shared.HarnessSubcommand;

/**
 * {@code harness providers}: the configured providers; without a subcommand it lists them.
 */
@Component
@Order(4)
@Command(
    name = "providers",
    mixinStandardHelpOptions = true,
    description = "Configure LLM providers: list, add, edit, remove, test.")
public class ProvidersCommand implements Callable<Integer>, HarnessSubcommand {

  private final ProvidersListCommand list;
  private final ProvidersAddCommand add;
  private final ProvidersEditCommand edit;
  private final ProvidersRemoveCommand remove;
  private final ProvidersTestCommand test;

  /**
   * Creates the command.
   *
   * @param list lists the providers
   * @param add adds a provider
   * @param edit changes a stored provider
   * @param remove removes a stored provider
   * @param test tries a provider
   */
  public ProvidersCommand(ProvidersListCommand list, ProvidersAddCommand add,
      ProvidersEditCommand edit, ProvidersRemoveCommand remove, ProvidersTestCommand test) {
    this.list = list;
    this.add = add;
    this.edit = edit;
    this.remove = remove;
    this.test = test;
  }

  @Override
  public List<Object> subcommands() {
    return List.of(list, add, edit, remove, test);
  }

  @Override
  public Integer call() {
    return list.call();
  }
}
