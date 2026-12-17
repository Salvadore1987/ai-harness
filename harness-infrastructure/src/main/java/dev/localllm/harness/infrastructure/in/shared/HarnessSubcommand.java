package dev.localllm.harness.infrastructure.in.shared;

/**
 * Marks a picocli {@code @Command} bean that the command line attaches as a subcommand of
 * {@code harness}, so that an adapter can add one without the CLI depending on it.
 *
 * <p>Subcommands are attached in the {@code @Order} of their beans.
 */
public interface HarnessSubcommand {
}
