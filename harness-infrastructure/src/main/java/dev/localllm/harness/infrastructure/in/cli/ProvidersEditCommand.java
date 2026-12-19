package dev.localllm.harness.infrastructure.in.cli;

import java.util.concurrent.Callable;

import org.jline.terminal.Terminal;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

import dev.localllm.harness.application.dto.command.SaveProviderCommand;
import dev.localllm.harness.application.dto.result.ProviderDefinitionResult;
import dev.localllm.harness.application.exception.ReadOnlyProviderException;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderSource;
import dev.localllm.harness.application.model.Secret;
import dev.localllm.harness.application.port.in.ListProviderDefinitionsQuery;
import dev.localllm.harness.application.port.in.SaveProviderUseCase;
import dev.localllm.harness.infrastructure.in.cli.mapper.ProviderCliMapper;

/**
 * {@code harness providers edit <id>}: changes the values given in the options and keeps the
 * others; the key changes only with {@code --set-key} or {@code --api-key-stdin}.
 */
@Component
@Command(
    name = "edit",
    mixinStandardHelpOptions = true,
    description = "Change a stored provider; options left out keep their values.")
public class ProvidersEditCommand implements Callable<Integer> {

  @Parameters(index = "0", paramLabel = "ID", converter = ProviderIdConverter.class,
      description = "Provider id.")
  private @Nullable ProviderId provider;

  @Option(names = "--set-key", description = "Ask for a new API key.")
  private boolean setKey;

  @Mixin
  private ProviderOptions options = new ProviderOptions();

  private final ListProviderDefinitionsQuery definitionsQuery;
  private final SaveProviderUseCase saveProviderUseCase;
  private final ProviderCliMapper mapper;
  private final ConsolePrompt prompt;
  private final Terminal terminal;

  /**
   * Creates the command.
   *
   * @param definitionsQuery finds the stored configuration
   * @param saveProviderUseCase stores the change
   * @param mapper builds the draft and the command
   * @param prompt asks for a new key
   * @param terminal terminal to print to
   */
  public ProvidersEditCommand(ListProviderDefinitionsQuery definitionsQuery,
      SaveProviderUseCase saveProviderUseCase, ProviderCliMapper mapper, ConsolePrompt prompt,
      Terminal terminal) {
    this.definitionsQuery = definitionsQuery;
    this.saveProviderUseCase = saveProviderUseCase;
    this.mapper = mapper;
    this.prompt = prompt;
    this.terminal = terminal;
  }

  @Override
  public Integer call() {
    ProviderDefinitionResult definition =
        ProviderDefinitions.find(definitionsQuery, mapper, provider);
    if (definition.source() == ProviderSource.ENVIRONMENT) {
      throw new ReadOnlyProviderException(definition.provider());
    }
    ProviderDefinitionResult saved = saveProviderUseCase.execute(mapper.toSaveCommand(
        SaveProviderCommand.Mode.UPDATE, mapper.toChangedDraft(definition, options, apiKey())));
    terminal.writer().println("Провайдер " + saved.provider() + " изменён: "
        + saved.displayName() + ", " + saved.baseUrl() + ", модель " + saved.defaultModel()
        + (saved.hasKey() ? ", ключ ••••" + saved.keyHint() : ", без ключа"));
    terminal.writer().flush();
    return CommandLine.ExitCode.OK;
  }

  private @Nullable Secret apiKey() {
    String text = "";
    if (options.isApiKeyFromStdin()) {
      text = prompt.readStandardInput();
    } else if (setKey) {
      text = prompt.askSecret("Новый API-ключ: ");
    }
    return text.isEmpty() ? null : Secret.of(text);
  }
}
