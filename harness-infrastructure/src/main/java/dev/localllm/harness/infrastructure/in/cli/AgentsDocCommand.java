package dev.localllm.harness.infrastructure.in.cli;

import java.nio.file.Path;
import java.util.concurrent.Callable;

import org.springframework.stereotype.Component;
import picocli.CommandLine.Command;
import picocli.CommandLine.ExitCode;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

import dev.localllm.harness.application.port.in.DescribeAgentsQuery;
import dev.localllm.harness.infrastructure.in.cli.mapper.AgentCliMapper;

/**
 * {@code harness agents doc [<file>]}: describes all agents of the directory in one document.
 */
@Component
@Command(
    name = "doc",
    mixinStandardHelpOptions = true,
    description = "Describe all agents in one Markdown document, for reading only.")
public class AgentsDocCommand implements Callable<Integer> {

  @Parameters(index = "0", arity = "0..1", paramLabel = "FILE",
      description = "File or directory to write to; ./harness-agents.md by default.")
  private String file = "";

  @Option(names = "--force", description = "Replace an existing file.")
  private boolean force;

  private final DescribeAgentsQuery describeAgentsQuery;
  private final AgentCliMapper mapper;
  private final AgentPrinter printer;
  private final AgentsDirectory directory;

  /**
   * Creates the command.
   *
   * @param describeAgentsQuery writes the document
   * @param mapper builds the commands and queries
   * @param printer prints the result
   * @param directory directory whose agents are used
   */
  public AgentsDocCommand(DescribeAgentsQuery describeAgentsQuery, AgentCliMapper mapper,
      AgentPrinter printer, AgentsDirectory directory) {
    this.describeAgentsQuery = describeAgentsQuery;
    this.mapper = mapper;
    this.printer = printer;
    this.directory = directory;
  }

  @Override
  public Integer call() {
    printer.println("Описание агентов: " + describeAgentsQuery.execute(
        mapper.toDescribeCriteria(directory.path(), Path.of(""), file, force)).file());
    return ExitCode.OK;
  }
}
