package dev.localllm.harness.infrastructure.in.cli;

import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Callable;

import org.jline.terminal.Terminal;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

import dev.localllm.harness.application.dto.result.DeletedProviderResult;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.port.in.DeleteProviderUseCase;
import dev.localllm.harness.infrastructure.config.HarnessProperties;
import dev.localllm.harness.infrastructure.in.cli.mapper.ProviderCliMapper;

/**
 * {@code harness providers remove <id>}: removes a stored provider and its key, after asking on
 * an interactive terminal. The start provider cannot be removed.
 */
@Component
@Command(
    name = "remove",
    mixinStandardHelpOptions = true,
    description = "Remove a stored provider and its API key.")
public class ProvidersRemoveCommand implements Callable<Integer> {

  private static final Set<String> YES = Set.of("y", "yes", "д", "да");

  @Parameters(index = "0", paramLabel = "ID", converter = ProviderIdConverter.class,
      description = "Provider id.")
  private @Nullable ProviderId provider;

  @Option(names = {"-y", "--yes"}, description = "Do not ask for confirmation.")
  private boolean confirmed;

  private final DeleteProviderUseCase deleteProviderUseCase;
  private final ProviderCliMapper mapper;
  private final HarnessProperties properties;
  private final ConsolePrompt prompt;
  private final Terminal terminal;

  /**
   * Creates the command.
   *
   * @param deleteProviderUseCase removes the provider
   * @param mapper builds the command
   * @param properties settings with the start provider, which stays
   * @param prompt asks for confirmation
   * @param terminal terminal to print to
   */
  public ProvidersRemoveCommand(DeleteProviderUseCase deleteProviderUseCase,
      ProviderCliMapper mapper, HarnessProperties properties, ConsolePrompt prompt,
      Terminal terminal) {
    this.deleteProviderUseCase = deleteProviderUseCase;
    this.mapper = mapper;
    this.properties = properties;
    this.prompt = prompt;
    this.terminal = terminal;
  }

  @Override
  public Integer call() {
    if (provider == null) {
      throw new IllegalStateException("picocli did not set the provider id");
    }
    if (!confirmed && prompt.interactive() && !YES.contains(prompt.ask(
        "Удалить провайдера " + provider + " и его ключ? [y/N] ").toLowerCase(Locale.ROOT))) {
      println("Отменено");
      return CommandLine.ExitCode.OK;
    }
    DeletedProviderResult deleted = deleteProviderUseCase.execute(
        mapper.toDeleteCommand(provider, properties.startProvider()));
    println("Провайдер " + deleted.provider() + " удалён"
        + (deleted.environmentRestored()
            ? ". Снова действует провайдер " + deleted.provider() + " из окружения"
            : ""));
    return CommandLine.ExitCode.OK;
  }

  private void println(String text) {
    terminal.writer().println(text);
    terminal.writer().flush();
  }
}
