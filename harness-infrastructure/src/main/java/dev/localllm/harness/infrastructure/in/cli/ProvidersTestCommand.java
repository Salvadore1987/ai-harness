package dev.localllm.harness.infrastructure.in.cli;

import java.util.concurrent.Callable;

import org.jline.terminal.Terminal;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Parameters;

import dev.localllm.harness.application.dto.result.ProviderDefinitionResult;
import dev.localllm.harness.application.dto.result.ProviderPresetResult;
import dev.localllm.harness.application.dto.result.ProviderTestResult;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.port.in.ListProviderDefinitionsQuery;
import dev.localllm.harness.application.port.in.ListProviderPresetsQuery;
import dev.localllm.harness.application.port.in.TestProviderUseCase;
import dev.localllm.harness.infrastructure.in.cli.mapper.ProviderCliMapper;

/**
 * {@code harness providers test <id>}: lists the models of a provider and asks its default model
 * for a short answer, with the stored key.
 */
@Component
@Command(
    name = "test",
    mixinStandardHelpOptions = true,
    description = "Try a provider: list its models and get a short answer of its default model.")
public class ProvidersTestCommand implements Callable<Integer> {

  private static final int REPLY_LIMIT = 200;

  @Parameters(index = "0", paramLabel = "ID", converter = ProviderIdConverter.class,
      description = "Provider id.")
  private @Nullable ProviderId provider;

  private final ListProviderDefinitionsQuery definitionsQuery;
  private final ListProviderPresetsQuery presetsQuery;
  private final TestProviderUseCase testProviderUseCase;
  private final ProviderCliMapper mapper;
  private final Terminal terminal;

  /**
   * Creates the command.
   *
   * @param definitionsQuery finds the configuration
   * @param presetsQuery gives the preset of a provider of the environment
   * @param testProviderUseCase tries the provider
   * @param mapper builds the draft and the command
   * @param terminal terminal to print to
   */
  public ProvidersTestCommand(ListProviderDefinitionsQuery definitionsQuery,
      ListProviderPresetsQuery presetsQuery, TestProviderUseCase testProviderUseCase,
      ProviderCliMapper mapper, Terminal terminal) {
    this.definitionsQuery = definitionsQuery;
    this.presetsQuery = presetsQuery;
    this.testProviderUseCase = testProviderUseCase;
    this.mapper = mapper;
    this.terminal = terminal;
  }

  @Override
  public Integer call() {
    ProviderDefinitionResult definition =
        ProviderDefinitions.find(definitionsQuery, mapper, provider);
    String preset = definition.preset() != null
        ? definition.preset()
        : presetsQuery.execute(mapper.toPresetsCriteria(definition.kind())).stream()
            .map(ProviderPresetResult::id)
            .findFirst()
            .orElse("");
    println("Проверяю " + definition.provider() + " (" + definition.baseUrl() + ")…");
    ProviderTestResult result = testProviderUseCase.execute(
        mapper.toTestCommand(mapper.toStoredDraft(definition, preset)));
    String reply = result.reply().strip().replaceAll("\\s+", " ");
    if (reply.length() > REPLY_LIMIT) {
      reply = reply.substring(0, REPLY_LIMIT) + "…";
    }
    println("Провайдер " + result.provider() + " работает: моделей " + result.models().size()
        + ", ответ " + definition.defaultModel() + ": " + reply);
    return CommandLine.ExitCode.OK;
  }

  private void println(String text) {
    terminal.writer().println(text);
    terminal.writer().flush();
  }
}
