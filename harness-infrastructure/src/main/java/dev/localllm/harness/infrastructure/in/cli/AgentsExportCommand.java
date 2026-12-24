package dev.localllm.harness.infrastructure.in.cli;

import java.nio.file.Path;
import java.util.concurrent.Callable;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import picocli.CommandLine.Command;
import picocli.CommandLine.ExitCode;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

import dev.localllm.harness.application.dto.result.ExportedAgentResult;
import dev.localllm.harness.application.model.WorkflowScope;
import dev.localllm.harness.application.port.in.ExportAgentUseCase;
import dev.localllm.harness.infrastructure.in.cli.mapper.AgentCliMapper;

/**
 * {@code harness agents export <name> [<file>]}: writes an agent to a file of its own.
 */
@Component
@Command(
    name = "export",
    mixinStandardHelpOptions = true,
    description = "Write an agent to a Markdown file, which Claude Code can read too.")
public class AgentsExportCommand implements Callable<Integer> {

  @Parameters(index = "0", paramLabel = "NAME", description = "Agent name.")
  private String name = "";

  @Parameters(index = "1", arity = "0..1", paramLabel = "FILE",
      description = "File or directory to write to; ./NAME.md by default.")
  private String file = "";

  @Option(names = "--scope", paramLabel = "SCOPE", converter = WorkflowScopeConverter.class,
      description = "project or global; by default the project agent, then the global one.")
  private @Nullable WorkflowScope scope;

  @Option(names = "--model-inherit",
      description = "Write model: inherit for Claude Code; the import restores the model.")
  private boolean modelInherit;

  @Option(names = "--force", description = "Replace an existing file.")
  private boolean force;

  private final ExportAgentUseCase exportAgentUseCase;
  private final AgentCliMapper mapper;
  private final AgentPrinter printer;
  private final AgentsDirectory directory;

  /**
   * Creates the command.
   *
   * @param exportAgentUseCase writes the file
   * @param mapper builds the commands and queries
   * @param printer prints the result
   * @param directory directory whose agents are used
   */
  public AgentsExportCommand(ExportAgentUseCase exportAgentUseCase, AgentCliMapper mapper,
      AgentPrinter printer, AgentsDirectory directory) {
    this.exportAgentUseCase = exportAgentUseCase;
    this.mapper = mapper;
    this.printer = printer;
    this.directory = directory;
  }

  @Override
  public Integer call() {
    ExportedAgentResult exported = exportAgentUseCase.execute(mapper.toExportCommand(name, scope,
        directory.path(), modelInherit, Path.of(""), file, force));
    printer.println("Агент " + name + " выгружен: " + exported.file());
    if (exported.foreignModel()) {
      printer.println("⚠ Claude Code не знает модель этого агента; файл для него — с опцией "
          + "--model-inherit");
    }
    return ExitCode.OK;
  }
}
