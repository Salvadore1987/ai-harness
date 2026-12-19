package dev.localllm.harness.infrastructure.in.cli;

import java.util.List;

import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.ExitCodeGenerator;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import picocli.CommandLine;

import dev.localllm.harness.infrastructure.in.cli.handlers.PicocliExceptionHandler;
import dev.localllm.harness.infrastructure.in.shared.HarnessSubcommand;

/**
 * Runs {@link HarnessCommand} once the Spring context is ready and exposes its exit code.
 *
 * <p>Subcommands are the {@link HarnessSubcommand} beans, so other driving adapters (such as
 * {@code serve}) plug in without the CLI depending on them. Disabled with
 * {@code harness.cli.enabled=false} so that tests can start the context without entering the
 * interactive loop.
 */
@Component
@ConditionalOnProperty(name = "harness.cli.enabled", havingValue = "true", matchIfMissing = true)
public class PicocliRunner implements CommandLineRunner, ExitCodeGenerator {

  private final HarnessCommand command;
  private final List<HarnessSubcommand> subcommands;
  private final PicocliExceptionHandler exceptionHandler;
  private int exitCode;

  /**
   * Creates the runner.
   *
   * @param command entry command bean
   * @param subcommands subcommand beans in their {@code @Order}
   * @param exceptionHandler reports failures of the commands
   */
  public PicocliRunner(
      HarnessCommand command,
      List<HarnessSubcommand> subcommands,
      PicocliExceptionHandler exceptionHandler) {
    this.command = command;
    this.subcommands = List.copyOf(subcommands);
    this.exceptionHandler = exceptionHandler;
  }

  @Override
  public void run(String... args) {
    CommandLine commandLine = new CommandLine(command);
    for (HarnessSubcommand subcommand : subcommands) {
      CommandLine nested = new CommandLine(subcommand);
      subcommand.subcommands().forEach(nested::addSubcommand);
      commandLine.addSubcommand(nested);
    }
    exitCode = commandLine
        .setExecutionExceptionHandler(exceptionHandler)
        .execute(args);
  }

  @Override
  public int getExitCode() {
    return exitCode;
  }
}
