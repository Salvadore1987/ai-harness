package dev.localllm.harness.infrastructure.out.secret;

import java.util.List;

/**
 * Runs a system command, so that the Keychain access can be tested without a Keychain.
 */
@FunctionalInterface
public interface CommandRunner {

  /**
   * Runs the command and waits for it.
   *
   * @param command program and arguments; never a secret, which goes to the standard input
   * @param input text for the standard input, empty for none
   * @return exit code and output
   */
  Result run(List<String> command, String input);

  /**
   * Outcome of a command.
   *
   * @param exitCode exit code
   * @param output standard output
   * @param error standard error
   */
  record Result(int exitCode, String output, String error) {
  }
}
