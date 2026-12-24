package dev.localllm.harness.infrastructure.in.cli;

import java.nio.file.Path;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import picocli.CommandLine.Option;

/**
 * Directory whose agents the subcommands of {@code harness agents} work with.
 */
@Component
public class AgentsDirectory {

  @Option(names = "--cwd",
      description = "Directory of the project, defaults to the current one.")
  private @Nullable Path workingDirectory;

  /**
   * The directory as an absolute path.
   *
   * @return the given directory or the current one
   */
  public Path path() {
    return (workingDirectory == null ? Path.of("") : workingDirectory)
        .toAbsolutePath().normalize();
  }
}
