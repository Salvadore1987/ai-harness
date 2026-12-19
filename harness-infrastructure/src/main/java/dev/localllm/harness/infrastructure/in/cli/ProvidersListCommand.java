package dev.localllm.harness.infrastructure.in.cli;

import java.io.PrintWriter;
import java.util.concurrent.Callable;

import org.jline.terminal.Terminal;
import org.springframework.stereotype.Component;
import picocli.CommandLine;
import picocli.CommandLine.Command;

import dev.localllm.harness.application.port.in.ListProviderDefinitionsQuery;
import dev.localllm.harness.application.port.in.ListProvidersQuery;
import dev.localllm.harness.infrastructure.config.HarnessProperties;
import dev.localllm.harness.infrastructure.in.cli.mapper.ProviderCliMapper;

/**
 * {@code harness providers list}: the providers with their protocol, model, key, source and
 * availability.
 */
@Component
@Command(
    name = "list",
    mixinStandardHelpOptions = true,
    description = "List the providers: protocol, default model, key, source, availability.")
public class ProvidersListCommand implements Callable<Integer> {

  private final ListProviderDefinitionsQuery definitionsQuery;
  private final ListProvidersQuery providersQuery;
  private final ProviderTablePrinter printer;
  private final ProviderCliMapper mapper;
  private final HarnessProperties properties;
  private final Terminal terminal;

  /**
   * Creates the command.
   *
   * @param definitionsQuery lists the configurations
   * @param providersQuery tells which providers are available
   * @param printer prints the table
   * @param mapper builds the queries
   * @param properties settings with the start provider
   * @param terminal terminal to print to
   */
  public ProvidersListCommand(ListProviderDefinitionsQuery definitionsQuery,
      ListProvidersQuery providersQuery, ProviderTablePrinter printer, ProviderCliMapper mapper,
      HarnessProperties properties, Terminal terminal) {
    this.definitionsQuery = definitionsQuery;
    this.providersQuery = providersQuery;
    this.printer = printer;
    this.mapper = mapper;
    this.properties = properties;
    this.terminal = terminal;
  }

  @Override
  public Integer call() {
    PrintWriter writer = terminal.writer();
    printer.print(writer, definitionsQuery.execute(mapper.toAllDefinitionsCriteria()),
        providersQuery.execute(mapper.toListProvidersCriteria(properties.startProvider())),
        properties.startProvider());
    writer.println("* — стартовый провайдер. Добавить: harness providers add");
    writer.flush();
    return CommandLine.ExitCode.OK;
  }
}
