package dev.localllm.harness.infrastructure.in.cli;

import java.io.PrintWriter;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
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
import dev.localllm.harness.application.dto.result.ProviderPresetResult;
import dev.localllm.harness.application.exception.InvalidProviderDefinitionException;
import dev.localllm.harness.application.exception.InvalidProviderDefinitionException.Problem;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.Secret;
import dev.localllm.harness.application.port.in.ListProviderPresetsQuery;
import dev.localllm.harness.application.port.in.SaveProviderUseCase;
import dev.localllm.harness.infrastructure.in.cli.TextTable.Column;
import dev.localllm.harness.infrastructure.in.cli.mapper.ProviderCliMapper;

/**
 * {@code harness providers add}: adds a provider from a preset. What the options leave out is
 * asked for on an interactive terminal: the preset, the id, the address and model of a preset
 * without them, and the API key, which is read without echo. Without a terminal the key comes
 * only from {@code --api-key-stdin}.
 */
@Component
@Command(
    name = "add",
    mixinStandardHelpOptions = true,
    description = "Add a provider from a preset; asks for what the options leave out.")
public class ProvidersAddCommand implements Callable<Integer> {

  @Parameters(arity = "0..1", paramLabel = "ID", converter = ProviderIdConverter.class,
      description = "Provider id; defaults to the preset id.")
  private @Nullable ProviderId provider;

  @Option(names = "--preset", paramLabel = "PRESET",
      description = "Preset, such as openai, deepseek or openai-compatible.")
  private @Nullable String preset;

  @Option(names = "--no-key", description = "Do not ask for an API key.")
  private boolean noKey;

  @Mixin
  private ProviderOptions options = new ProviderOptions();

  private final ListProviderPresetsQuery presetsQuery;
  private final SaveProviderUseCase saveProviderUseCase;
  private final ProviderCliMapper mapper;
  private final ConsolePrompt prompt;
  private final Terminal terminal;

  /**
   * Creates the command.
   *
   * @param presetsQuery lists the presets
   * @param saveProviderUseCase stores the provider
   * @param mapper builds the draft and the command
   * @param prompt asks for what the options leave out
   * @param terminal terminal to print to
   */
  public ProvidersAddCommand(ListProviderPresetsQuery presetsQuery,
      SaveProviderUseCase saveProviderUseCase, ProviderCliMapper mapper, ConsolePrompt prompt,
      Terminal terminal) {
    this.presetsQuery = presetsQuery;
    this.saveProviderUseCase = saveProviderUseCase;
    this.mapper = mapper;
    this.prompt = prompt;
    this.terminal = terminal;
  }

  @Override
  public Integer call() {
    List<ProviderPresetResult> presets = presetsQuery.execute(mapper.toAllPresetsCriteria());
    Optional<ProviderPresetResult> chosen = choosePreset(presets);
    if (chosen.isEmpty()) {
      return CommandLine.ExitCode.USAGE;
    }
    ProviderPresetResult selected = chosen.get();
    ProviderId id = provider != null ? provider : askId(selected);
    askMissingValues(selected);
    Secret apiKey = apiKey(selected);
    ProviderDefinitionResult saved = saveProviderUseCase.execute(mapper.toSaveCommand(
        SaveProviderCommand.Mode.CREATE,
        mapper.toNewDraft(id, selected.id(), options, apiKey)));
    PrintWriter writer = terminal.writer();
    writer.println("Провайдер " + saved.provider() + " добавлен: " + saved.displayName() + ", "
        + saved.baseUrl() + ", модель " + saved.defaultModel()
        + (saved.hasKey() ? ", ключ ••••" + saved.keyHint() : ", без ключа"));
    writer.println("Проверить: harness providers test " + saved.provider()
        + ". Выбрать: harness --provider " + saved.provider() + " или /provider "
        + saved.provider());
    writer.flush();
    return CommandLine.ExitCode.OK;
  }

  private Optional<ProviderPresetResult> choosePreset(List<ProviderPresetResult> presets) {
    if (preset != null) {
      String wanted = preset.strip().toLowerCase(Locale.ROOT);
      return Optional.of(presets.stream()
          .filter(candidate -> candidate.id().equals(wanted))
          .findFirst()
          .orElseThrow(() -> new InvalidProviderDefinitionException(
              Problem.UNKNOWN_PRESET, "no preset " + wanted)));
    }
    printPresets(presets);
    if (!prompt.interactive()) {
      println("Укажите шаблон: harness providers add --preset <шаблон>");
      return Optional.empty();
    }
    while (true) {
      String answer = prompt.ask("Шаблон (номер или имя): ");
      if (answer.isEmpty()) {
        throw new InputCancelledException();
      }
      Optional<ProviderPresetResult> found = find(presets, answer);
      if (found.isPresent()) {
        return found;
      }
      println("Нет такого шаблона: " + answer);
    }
  }

  private static Optional<ProviderPresetResult> find(List<ProviderPresetResult> presets,
      String answer) {
    String wanted = answer.toLowerCase(Locale.ROOT);
    if (wanted.chars().allMatch(Character::isDigit)) {
      int index = Integer.parseInt(wanted) - 1;
      return index >= 0 && index < presets.size()
          ? Optional.of(presets.get(index))
          : Optional.empty();
    }
    return presets.stream().filter(candidate -> candidate.id().equals(wanted)).findFirst();
  }

  private void printPresets(List<ProviderPresetResult> presets) {
    TextTable table = new TextTable(List.of(Column.right("№"), Column.left("ШАБЛОН"),
        Column.left("ПРОВАЙДЕР"), Column.left("МОДЕЛЬ")));
    for (int i = 0; i < presets.size(); i++) {
      ProviderPresetResult candidate = presets.get(i);
      table.addRow(String.valueOf(i + 1), candidate.id(), candidate.displayName(),
          candidate.defaultModel() == null ? "задаётся" : candidate.defaultModel());
    }
    PrintWriter writer = terminal.writer();
    table.lines().forEach(writer::println);
    writer.flush();
  }

  private ProviderId askId(ProviderPresetResult selected) {
    if (!prompt.interactive()) {
      return ProviderId.of(selected.id());
    }
    String answer = prompt.ask("Id провайдера [" + selected.id() + "]: ");
    return ProviderIdConverter.parse(answer.isEmpty() ? selected.id() : answer)
        .orElseThrow(() -> new CommandLine.TypeConversionException(
            "expected a provider id such as openai or work-llm, got '" + answer + "'"));
  }

  private void askMissingValues(ProviderPresetResult selected) {
    if (!prompt.interactive()) {
      return;
    }
    if (selected.baseUrl() == null && options.getBaseUrl() == null) {
      String answer = prompt.ask("Адрес API (например, http://localhost:8000/v1): ");
      if (!answer.isEmpty()) {
        options.setBaseUrl(address(answer));
      }
    }
    if (selected.defaultModel() == null && options.getDefaultModel() == null) {
      String answer = prompt.ask("Модель по умолчанию: ");
      if (!answer.isEmpty()) {
        options.setDefaultModel(answer);
      }
    }
  }

  private static URI address(String text) {
    try {
      return URI.create(text);
    } catch (IllegalArgumentException e) {
      throw new InvalidProviderDefinitionException(Problem.BASE_URL, "not an address: " + text);
    }
  }

  private @Nullable Secret apiKey(ProviderPresetResult selected) {
    if (options.isApiKeyFromStdin()) {
      return secret(prompt.readStandardInput());
    }
    if (noKey || selected.kind() == ProviderKind.OLLAMA || !prompt.interactive()) {
      return null;
    }
    StringBuilder question = new StringBuilder("API-ключ");
    if (selected.keysPage() != null) {
      question.append(" (создать: ").append(selected.keysPage()).append(')');
    }
    if (!selected.keyRequired()) {
      question.append(", Enter — без ключа");
    }
    return secret(prompt.askSecret(question.append(": ").toString()));
  }

  private static @Nullable Secret secret(String text) {
    return text.isEmpty() ? null : Secret.of(text);
  }

  private void println(String text) {
    terminal.writer().println(text);
    terminal.writer().flush();
  }
}
