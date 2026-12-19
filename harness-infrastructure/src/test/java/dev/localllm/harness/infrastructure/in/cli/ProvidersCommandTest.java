package dev.localllm.harness.infrastructure.in.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import picocli.CommandLine;

import dev.localllm.harness.application.dto.command.DeleteProviderCommand;
import dev.localllm.harness.application.dto.command.ProviderDraft;
import dev.localllm.harness.application.dto.command.SaveProviderCommand;
import dev.localllm.harness.application.dto.command.TestProviderCommand;
import dev.localllm.harness.application.dto.result.DeletedProviderResult;
import dev.localllm.harness.application.dto.result.ProviderDefinitionResult;
import dev.localllm.harness.application.dto.result.ProviderTestResult;
import dev.localllm.harness.application.exception.InvalidProviderDefinitionException;
import dev.localllm.harness.application.exception.ProviderNotFoundException;
import dev.localllm.harness.application.exception.ReadOnlyProviderException;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.dto.result.ProviderOverridesResult;
import dev.localllm.harness.application.model.ProviderSource;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ProviderModel;
import dev.localllm.harness.application.port.in.ListProviderDefinitionsQuery;
import dev.localllm.harness.application.port.in.ListProviderPresetsQuery;
import dev.localllm.harness.infrastructure.TestProperties;
import dev.localllm.harness.infrastructure.TestTerminals;
import dev.localllm.harness.infrastructure.config.HarnessProperties;
import dev.localllm.harness.infrastructure.in.cli.mapper.ProviderCliMapper;

class ProvidersCommandTest {

  private final TestTerminals.Captured terminal = TestTerminals.interactive();
  private final ProviderCliMapper mapper = Mappers.getMapper(ProviderCliMapper.class);
  private final HarnessProperties properties =
      TestProperties.create(Path.of("build/harness-home"), false);
  private final List<ProviderDefinitionResult> definitions = new ArrayList<>(
      List.of(ProviderCliFixtures.ollama(), ProviderCliFixtures.work()));
  private final ListProviderDefinitionsQuery definitionsQuery =
      criteria -> List.copyOf(definitions);
  private final ListProviderPresetsQuery presetsQuery = criteria -> criteria.kind() == null
      ? ProviderCliFixtures.PRESETS
      : ProviderCliFixtures.PRESETS.stream()
          .filter(preset -> preset.kind() == criteria.kind())
          .toList();
  private final AtomicReference<SaveProviderCommand> saved = new AtomicReference<>();
  private final AtomicReference<Exception> failure = new AtomicReference<>();

  @Test
  void add_WithPresetAndKeyFromStandardInput_SavesNewProviderWithTheKey() {
    // Arrange
    FakeConsolePrompt prompt = FakeConsolePrompt.piped("sk-from-pipe");

    // Act
    int exitCode = run(add(prompt), "--preset", "DeepSeek", "--api-key-stdin");

    // Assert
    assertThat(exitCode).isZero();
    assertThat(saved.get().mode()).isEqualTo(SaveProviderCommand.Mode.CREATE);
    ProviderDraft draft = saved.get().draft();
    assertThat(draft.provider()).isEqualTo(ProviderId.of("deepseek"));
    assertThat(draft.preset()).isEqualTo("deepseek");
    assertThat(draft.baseUrl()).isNull();
    assertThat(draft.defaultModel()).isNull();
    assertThat(draft.apiKey()).isNotNull();
    assertThat(draft.apiKey().reveal()).isEqualTo("sk-from-pipe");
    assertThat(terminal.plainText()).contains("добавлен", "harness providers test")
        .doesNotContain("sk-from-pipe");
  }

  @Test
  void add_InteractiveWithoutOptions_AsksPresetIdAddressModelAndOptionalKey() {
    // Arrange
    FakeConsolePrompt prompt =
        FakeConsolePrompt.answering("3", "local", "http://localhost:8000/v1", "qwen", "");

    // Act
    int exitCode = run(add(prompt));

    // Assert
    assertThat(exitCode).isZero();
    ProviderDraft draft = saved.get().draft();
    assertThat(draft.provider()).isEqualTo(ProviderId.of("local"));
    assertThat(draft.preset()).isEqualTo("openai-compatible");
    assertThat(draft.baseUrl()).isEqualTo(URI.create("http://localhost:8000/v1"));
    assertThat(draft.defaultModel()).isEqualTo("qwen");
    assertThat(draft.apiKey()).isNull();
    assertThat(prompt.secretQuestions()).singleElement().asString().contains("без ключа");
    assertThat(terminal.plainText()).contains("deepseek", "Свой OpenAI-совместимый");
  }

  @Test
  void add_InteractiveForPresetWithKeysPage_AsksForTheKeyWithoutEchoAndPointsToThePage() {
    // Arrange
    FakeConsolePrompt prompt = FakeConsolePrompt.answering("deepseek", "", "sk-typed");

    // Act
    run(add(prompt));

    // Assert
    ProviderDraft draft = saved.get().draft();
    assertThat(draft.provider()).isEqualTo(ProviderId.of("deepseek"));
    assertThat(draft.apiKey()).isNotNull();
    assertThat(draft.apiKey().reveal()).isEqualTo("sk-typed");
    assertThat(prompt.secretQuestions()).singleElement().asString()
        .contains("https://platform.deepseek.com/api_keys").doesNotContain("без ключа");
    assertThat(terminal.plainText()).doesNotContain("sk-typed");
  }

  @Test
  void add_ForOllamaPreset_DoesNotAskForAKey() {
    // Arrange
    FakeConsolePrompt prompt = FakeConsolePrompt.answering("lan-ollama");

    // Act
    run(add(prompt), "--preset", "ollama", "--base-url", "http://gpu-box:11434");

    // Assert
    assertThat(saved.get().draft().provider()).isEqualTo(ProviderId.of("lan-ollama"));
    assertThat(saved.get().draft().baseUrl()).isEqualTo(URI.create("http://gpu-box:11434"));
    assertThat(prompt.secretQuestions()).isEmpty();
  }

  @Test
  void add_WithModelOptions_PutsWindowsReasoningAndHeadersInTheDraft() {
    // Arrange
    FakeConsolePrompt prompt = FakeConsolePrompt.piped("");

    // Act
    run(add(prompt), "work", "--preset", "openai-compatible", "--base-url", "http://vllm:8000/v1",
        "--model", "qwen", "--context", "qwen=131072", "--reasoning", "qwen", "--header",
        "X-Team=core", "--fallback-context-length", "32768");

    // Assert
    ProviderDraft draft = saved.get().draft();
    assertThat(draft.models()).containsExactly(new ProviderModel("qwen", 131_072, true));
    assertThat(draft.headers()).containsExactly(Map.entry("X-Team", "core"));
    assertThat(draft.fallbackContextLength()).isEqualTo(32_768);
    assertThat(draft.apiKey()).isNull();
  }

  @Test
  void add_InteractiveClaudeCode_AsksTheChoicesNoKeyForASubscriptionAndWarnsAboutTheLicense() {
    // Arrange
    FakeConsolePrompt prompt = FakeConsolePrompt.answering("", "", "high");

    // Act
    int exitCode = run(add(prompt), "--preset", "claude-code");

    // Assert
    assertThat(exitCode).isZero();
    ProviderDraft draft = saved.get().draft();
    assertThat(draft.provider()).isEqualTo(ProviderId.of("claude-code"));
    assertThat(draft.options()).containsExactly(Map.entry("effort", "high"));
    assertThat(draft.apiKey()).isNull();
    assertThat(prompt.secretQuestions()).isEmpty();
    assertThat(terminal.plainText())
        .contains("вход по подписке (claude /login)", "claude из PATH")
        .contains("Подписку можно использовать только лично");
  }

  @Test
  void add_ClaudeCodeWithApiKeyOption_AsksForTheKey() {
    // Arrange
    FakeConsolePrompt prompt = FakeConsolePrompt.answering("cc", "", "sk-ant-typed");

    // Act
    run(add(prompt), "--preset", "claude-code", "--option", "auth=api-key",
        "--option", "executable=/opt/claude/bin/claude");

    // Assert
    ProviderDraft draft = saved.get().draft();
    assertThat(draft.options()).containsEntry("auth", "api-key")
        .containsEntry("executable", "/opt/claude/bin/claude");
    assertThat(draft.apiKey()).isNotNull();
    assertThat(draft.apiKey().reveal()).isEqualTo("sk-ant-typed");
    assertThat(terminal.plainText()).contains("вход по API-ключу", "/opt/claude/bin/claude")
        .doesNotContain("Подписку можно", "sk-ant-typed");
  }

  @Test
  void edit_RemoveOption_KeepsTheOtherStoredOptions() {
    // Arrange
    definitions.add(new ProviderDefinitionResult(ProviderId.of("claude-code"), "Claude Code",
        ProviderKind.CLAUDE_CODE, "claude-code", URI.create("https://api.anthropic.com"), "opus",
        List.of(), Map.of(), null, Map.of("auth", "api-key", "effort", "high"),
        ProviderSource.STORED, true, "1234", new ProviderOverridesResult(null, null, null,
            List.of(), Map.of("auth", "api-key", "effort", "high"))));

    // Act
    run(edit(FakeConsolePrompt.answering()), "claude-code", "--remove-option", "effort");

    // Assert
    assertThat(saved.get().draft().options()).containsExactly(Map.entry("auth", "api-key"));
  }

  @Test
  void add_WithoutPresetAndTerminal_ListsPresetsAndSavesNothing() {
    // Arrange
    FakeConsolePrompt prompt = FakeConsolePrompt.piped("");

    // Act
    int exitCode = run(add(prompt));

    // Assert
    assertThat(exitCode).isEqualTo(CommandLine.ExitCode.USAGE);
    assertThat(saved.get()).isNull();
    assertThat(terminal.plainText()).contains("deepseek", "--preset");
  }

  @Test
  void add_WithUnknownPreset_FailsWithoutSaving() {
    // Act
    run(add(FakeConsolePrompt.piped("")), "--preset", "nope");

    // Assert
    assertThat(failure.get()).isInstanceOfSatisfying(InvalidProviderDefinitionException.class,
        error -> assertThat(error.getProblem())
            .isEqualTo(InvalidProviderDefinitionException.Problem.UNKNOWN_PRESET));
    assertThat(saved.get()).isNull();
  }

  @Test
  void edit_WithOptions_StartsFromStoredValuesAndChangesOnlyTheGivenOnes() {
    // Act
    int exitCode = run(edit(FakeConsolePrompt.piped("")), "work-deepseek", "--model",
        "deepseek-flash", "--remove-header", "X-Team", "--header", "X-Env=prod");

    // Assert
    assertThat(exitCode).isZero();
    assertThat(saved.get().mode()).isEqualTo(SaveProviderCommand.Mode.UPDATE);
    ProviderDraft draft = saved.get().draft();
    assertThat(draft.preset()).isEqualTo("deepseek");
    assertThat(draft.displayName()).isEqualTo("Work DeepSeek");
    assertThat(draft.baseUrl()).isNull();
    assertThat(draft.defaultModel()).isEqualTo("deepseek-flash");
    assertThat(draft.models()).containsExactly(new ProviderModel("own-model", 32_768, false));
    assertThat(draft.headers()).containsExactly(Map.entry("X-Env", "prod"));
    assertThat(draft.apiKey()).isNull();
    assertThat(terminal.plainText()).contains("изменён");
  }

  @Test
  void edit_WithSetKey_AsksForTheNewKeyWithoutEcho() {
    // Arrange
    FakeConsolePrompt prompt = FakeConsolePrompt.answering("sk-new");

    // Act
    run(edit(prompt), "work-deepseek", "--set-key");

    // Assert
    assertThat(saved.get().draft().apiKey()).isNotNull();
    assertThat(saved.get().draft().apiKey().reveal()).isEqualTo("sk-new");
    assertThat(prompt.secretQuestions()).hasSize(1);
  }

  @Test
  void edit_ProviderOfTheEnvironment_IsRefused() {
    // Act
    run(edit(FakeConsolePrompt.piped("")), "ollama", "--model", "llama3");

    // Assert
    assertThat(failure.get()).isInstanceOf(ReadOnlyProviderException.class);
    assertThat(saved.get()).isNull();
  }

  @Test
  void edit_UnknownProvider_FailsAsNotFound() {
    // Act
    run(edit(FakeConsolePrompt.piped("")), "nobody");

    // Assert
    assertThat(failure.get()).isInstanceOf(ProviderNotFoundException.class);
  }

  @Test
  void remove_Confirmed_DeletesKeepingTheStartProvider() {
    // Arrange
    AtomicReference<DeleteProviderCommand> deleted = new AtomicReference<>();

    // Act
    run(remove(FakeConsolePrompt.answering("y"), deleted), "work-deepseek");

    // Assert
    assertThat(deleted.get().provider()).isEqualTo(ProviderCliFixtures.WORK);
    assertThat(deleted.get().activeProvider()).isEqualTo(properties.startProvider());
    assertThat(terminal.plainText()).contains("Провайдер work-deepseek удалён");
  }

  @Test
  void remove_NotConfirmed_DeletesNothing() {
    // Arrange
    AtomicReference<DeleteProviderCommand> deleted = new AtomicReference<>();

    // Act
    run(remove(FakeConsolePrompt.answering("n"), deleted), "work-deepseek");

    // Assert
    assertThat(deleted.get()).isNull();
    assertThat(terminal.plainText()).contains("Отменено");
  }

  @Test
  void remove_WithYes_DoesNotAsk() {
    // Arrange
    AtomicReference<DeleteProviderCommand> deleted = new AtomicReference<>();
    FakeConsolePrompt prompt = FakeConsolePrompt.answering();

    // Act
    run(remove(prompt, deleted), "work-deepseek", "--yes");

    // Assert
    assertThat(deleted.get()).isNotNull();
    assertThat(prompt.questions()).isEmpty();
  }

  @Test
  void test_StoredProvider_TriesItsOwnValuesWithTheStoredKey() {
    // Arrange
    AtomicReference<TestProviderCommand> tried = new AtomicReference<>();

    // Act
    int exitCode = run(test(tried), "work-deepseek");

    // Assert
    assertThat(exitCode).isZero();
    ProviderDraft draft = tried.get().draft();
    assertThat(draft.preset()).isEqualTo("deepseek");
    assertThat(draft.displayName()).isEqualTo("Work DeepSeek");
    assertThat(draft.baseUrl()).isNull();
    assertThat(draft.models()).containsExactly(new ProviderModel("own-model", 32_768, false));
    assertThat(draft.apiKey()).isNull();
    assertThat(terminal.plainText())
        .contains("Провайдер work-deepseek работает: моделей 2, ответ deepseek-v4-pro: OK");
  }

  @Test
  void test_ProviderOfTheEnvironment_UsesThePresetOfItsKindAndItsValues() {
    // Arrange
    AtomicReference<TestProviderCommand> tried = new AtomicReference<>();

    // Act
    run(test(tried), "ollama");

    // Assert
    ProviderDraft draft = tried.get().draft();
    assertThat(draft.preset()).isEqualTo("ollama");
    assertThat(draft.baseUrl()).isEqualTo(URI.create("http://localhost:11434"));
    assertThat(draft.defaultModel()).isEqualTo("qwen3.5:27b");
  }

  @Test
  void list_PrintsTheTableMarkingTheStartProvider() {
    // Arrange
    ProvidersListCommand list = new ProvidersListCommand(definitionsQuery,
        criteria -> ProviderCliFixtures.summaries(), new ProviderTablePrinter(), mapper,
        properties, terminal.terminal());

    // Act
    int exitCode = run(list);

    // Assert
    assertThat(exitCode).isZero();
    assertThat(terminal.plainText()).containsPattern("\\* +ollama")
        .contains("work-deepseek", "••••1234", "harness providers add");
  }

  @Test
  void providers_WithoutSubcommand_ListsAndOffersTheSubcommands() {
    // Arrange
    ProvidersListCommand list = new ProvidersListCommand(definitionsQuery,
        criteria -> ProviderCliFixtures.summaries(), new ProviderTablePrinter(), mapper,
        properties, terminal.terminal());
    FakeConsolePrompt prompt = FakeConsolePrompt.piped("");
    ProvidersCommand providers = new ProvidersCommand(list, add(prompt), edit(prompt),
        remove(prompt, new AtomicReference<>()), test(new AtomicReference<>()));

    // Act
    Integer exitCode = providers.call();

    // Assert
    assertThat(exitCode).isZero();
    assertThat(providers.subcommands()).hasSize(5);
    assertThat(terminal.plainText()).contains("work-deepseek");
  }

  private ProvidersAddCommand add(FakeConsolePrompt prompt) {
    return new ProvidersAddCommand(presetsQuery, this::save, mapper, prompt,
        terminal.terminal());
  }

  private ProvidersEditCommand edit(FakeConsolePrompt prompt) {
    return new ProvidersEditCommand(definitionsQuery, this::save, mapper, prompt,
        terminal.terminal());
  }

  private ProvidersRemoveCommand remove(FakeConsolePrompt prompt,
      AtomicReference<DeleteProviderCommand> deleted) {
    return new ProvidersRemoveCommand(command -> {
      deleted.set(command);
      return new DeletedProviderResult(command.provider(), false);
    }, mapper, properties, prompt, terminal.terminal());
  }

  private ProvidersTestCommand test(AtomicReference<TestProviderCommand> tried) {
    return new ProvidersTestCommand(definitionsQuery, presetsQuery, command -> {
      tried.set(command);
      return new ProviderTestResult(command.draft().provider(), List.of("a", "b"), " OK\n");
    }, mapper, terminal.terminal());
  }

  private ProviderDefinitionResult save(SaveProviderCommand command) {
    saved.set(command);
    ProviderDefinitionResult stored = ProviderCliFixtures.work();
    boolean claudeCode = "claude-code".equals(command.draft().preset());
    return new ProviderDefinitionResult(command.draft().provider(), stored.displayName(),
        claudeCode ? ProviderKind.CLAUDE_CODE : stored.kind(), command.draft().preset(),
        stored.baseUrl(), claudeCode ? "opus" : stored.defaultModel(), stored.models(),
        command.draft().headers(), null,
        Objects.requireNonNullElse(command.draft().options(), Map.of()), stored.source(),
        command.draft().apiKey() != null, "1234", stored.overrides());
  }

  private int run(Object command, String... args) {
    return new CommandLine(command)
        .setExecutionExceptionHandler((error, commandLine, parseResult) -> {
          failure.set(error);
          return 1;
        })
        .execute(args);
  }
}
