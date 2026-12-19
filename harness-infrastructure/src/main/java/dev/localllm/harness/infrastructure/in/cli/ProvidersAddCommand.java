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
import dev.localllm.harness.application.dto.result.ProviderOptionChoiceResult;
import dev.localllm.harness.application.dto.result.ProviderOptionResult;
import dev.localllm.harness.application.dto.result.ProviderPresetResult;
import dev.localllm.harness.application.exception.InvalidProviderDefinitionException;
import dev.localllm.harness.application.exception.InvalidProviderDefinitionException.Problem;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ProviderOptionType;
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

  /** Options of the Claude Code preset this command names for people (ADR-013). */
  private static final String AUTH_OPTION = "auth";
  private static final String EFFORT_OPTION = "effort";
  private static final String EXECUTABLE_OPTION = "executable";
  private static final String API_KEY_AUTH = "api-key";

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
    askChoices(selected);
    Secret apiKey = apiKey(selected);
    ProviderDefinitionResult saved = saveProviderUseCase.execute(mapper.toSaveCommand(
        SaveProviderCommand.Mode.CREATE,
        mapper.toNewDraft(id, selected.id(), options, apiKey)));
    PrintWriter writer = terminal.writer();
    if (saved.kind() == ProviderKind.CLAUDE_CODE) {
      describeClaudeCode(saved, writer);
    } else {
      writer.println("Провайдер " + saved.provider() + " добавлен: " + saved.displayName()
          + ", " + saved.baseUrl() + ", модель " + saved.defaultModel()
          + (saved.hasKey() ? ", ключ ••••" + saved.keyHint() : ", без ключа"));
    }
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

  /**
   * Asks the choice options of the kind the command leaves out, such as the sign-in mode of
   * Claude Code; Enter keeps the default of the preset.
   */
  private void askChoices(ProviderPresetResult selected) {
    if (!prompt.interactive()) {
      return;
    }
    for (ProviderOptionResult option : selected.options()) {
      if (option.type() == ProviderOptionType.CHOICE
          && !options.getKindOptions().containsKey(option.name())) {
        askChoice(option);
      }
    }
  }

  private void askChoice(ProviderOptionResult option) {
    List<String> values = option.choices().stream()
        .map(ProviderOptionChoiceResult::value).toList();
    String question = optionLabel(option.name()) + " (" + String.join(", ", values) + ")"
        + (option.defaultValue() == null ? ", Enter — не задавать" : " [" + option.defaultValue()
            + "]") + ": ";
    while (true) {
      String answer = prompt.ask(question);
      if (answer.isEmpty()) {
        return;
      }
      if (values.contains(answer)) {
        options.putKindOption(option.name(), answer);
        return;
      }
      println("Допустимо: " + String.join(", ", values));
    }
  }

  private static String optionLabel(String name) {
    return switch (name) {
      case AUTH_OPTION -> "Вход";
      case EFFORT_OPTION -> "Глубина размышлений";
      default -> name;
    };
  }

  /**
   * Whether the provider takes a key: the preset requires one, or the chosen options do; a
   * preset whose key depends on an option takes none until such a value is chosen.
   */
  private boolean takesKey(ProviderPresetResult selected) {
    if (selected.keyRequired()) {
      return true;
    }
    boolean keyByChoice = false;
    for (ProviderOptionResult option : selected.options()) {
      String value = options.getKindOptions().getOrDefault(option.name(), option.defaultValue());
      for (ProviderOptionChoiceResult choice : option.choices()) {
        if (choice.requiresKey()) {
          keyByChoice = true;
          if (choice.value().equals(value)) {
            return true;
          }
        }
      }
    }
    return !keyByChoice;
  }

  private void describeClaudeCode(ProviderDefinitionResult saved, PrintWriter writer) {
    String auth = saved.options().getOrDefault(AUTH_OPTION, "");
    String executable = saved.options().get(EXECUTABLE_OPTION);
    writer.println("Провайдер " + saved.provider() + " добавлен: " + saved.displayName()
        + ", модель " + saved.defaultModel() + ", claude "
        + (executable == null ? "из PATH" : executable)
        + (API_KEY_AUTH.equals(auth)
            ? ", вход по API-ключу ••••" + saved.keyHint() : ", вход по подписке (claude /login)"));
    if (!API_KEY_AUTH.equals(auth)) {
      writer.println("Подписку можно использовать только лично, со своим неизменённым claude. "
          + "Если harness пользуются другие люди, нужен вход по ключу: "
          + "harness providers edit " + saved.provider() + " --option auth=api-key --set-key");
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
    if (noKey || selected.kind() == ProviderKind.OLLAMA || !prompt.interactive()
        || !takesKey(selected)) {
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
