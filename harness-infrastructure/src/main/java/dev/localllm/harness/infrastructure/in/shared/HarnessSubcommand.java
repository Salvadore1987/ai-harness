package dev.localllm.harness.infrastructure.in.shared;

import java.util.List;

/**
 * Marks a picocli {@code @Command} bean that the command line attaches as a subcommand of
 * {@code harness}, so that an adapter can add one without the CLI depending on it.
 *
 * <p>Subcommands are attached in the {@code @Order} of their beans.
 */
public interface HarnessSubcommand {

  /**
   * Command beans attached under this subcommand, such as {@code add} under
   * {@code providers}.
   *
   * @return nested commands in their order; empty by default
   */
  default List<Object> subcommands() {
    return List.of();
  }
}
