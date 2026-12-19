package dev.localllm.harness.infrastructure.in.cli;

import java.io.PrintWriter;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;

import org.jline.terminal.Terminal;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.dto.result.ProviderResult;
import dev.localllm.harness.application.dto.result.ProviderSummaryResult;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.port.in.ListProviderDefinitionsQuery;
import dev.localllm.harness.application.port.in.ListProvidersQuery;
import dev.localllm.harness.application.port.in.StartSessionUseCase;
import dev.localllm.harness.application.port.in.SwitchProviderUseCase;
import dev.localllm.harness.infrastructure.in.cli.mapper.ProviderCliMapper;
import dev.localllm.harness.infrastructure.in.cli.mapper.ReplCliMapper;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

/**
 * Slash command {@code /provider}: lists the LLM providers or switches to one.
 */
@Component
public class ProviderSlashCommands {

  private static final String ROW = "%s%-10s %-11s %s%n";

  private final ListProvidersQuery listProvidersQuery;
  private final ListProviderDefinitionsQuery definitionsQuery;
  private final ProviderTablePrinter tablePrinter;
  private final ProviderCliMapper providerMapper;
  private final SwitchProviderUseCase switchProviderUseCase;
  private final StartSessionUseCase startSessionUseCase;
  private final ModelSlashCommands modelCommands;
  private final ReplCliMapper mapper;
  private final Terminal terminal;

  /**
   * Creates the command.
   *
   * @param listProvidersQuery lists the providers for {@code /provider}
   * @param definitionsQuery lists the configurations for {@code /providers}
   * @param tablePrinter prints the table of {@code /providers}
   * @param providerMapper builds the query of the configurations
   * @param switchProviderUseCase validates the provider for {@code /provider <name>}
   * @param startSessionUseCase starts the session of the new provider
   * @param modelCommands validates the default model of the new provider
   * @param mapper builds commands from the CLI state
   * @param terminal terminal to print to
   */
  public ProviderSlashCommands(
      ListProvidersQuery listProvidersQuery,
      ListProviderDefinitionsQuery definitionsQuery,
      ProviderTablePrinter tablePrinter,
      ProviderCliMapper providerMapper,
      SwitchProviderUseCase switchProviderUseCase,
      StartSessionUseCase startSessionUseCase,
      ModelSlashCommands modelCommands,
      ReplCliMapper mapper,
      Terminal terminal) {
    this.listProvidersQuery = listProvidersQuery;
    this.definitionsQuery = definitionsQuery;
    this.tablePrinter = tablePrinter;
    this.providerMapper = providerMapper;
    this.switchProviderUseCase = switchProviderUseCase;
    this.startSessionUseCase = startSessionUseCase;
    this.modelCommands = modelCommands;
    this.mapper = mapper;
    this.terminal = terminal;
  }

  /**
   * {@code /provider [name]}: lists the providers or switches to one in a new session with its
   * default model.
   *
   * @param session CLI state
   * @param argument provider name, empty to list
   */
  public void provider(SessionState session, String argument) {
    if (argument.isEmpty()) {
      list(session);
      return;
    }
    List<ProviderSummaryResult> providers =
        listProvidersQuery.execute(mapper.toListProvidersCriteria(session));
    Optional<ProviderId> requested = ProviderIdConverter.parse(argument)
        .filter(id -> providers.stream().anyMatch(provider -> provider.provider().equals(id)));
    if (requested.isEmpty()) {
      println("Неизвестный провайдер " + argument + ". Доступны: " + providers.stream()
          .map(provider -> provider.provider().value())
          .collect(Collectors.joining(", ")));
      return;
    }
    if (requested.get().equals(session.getProvider())) {
      println("Провайдер " + requested.get() + " уже активен");
      return;
    }
    ProviderResult selected =
        switchProviderUseCase.execute(mapper.toSwitchProviderCommand(requested.get()));
    session.applyProvider(selected);
    session.startNew(
        startSessionUseCase.execute(mapper.toStartSessionCommand(session)).sessionId());
    println("Провайдер: " + selected.provider()
        + ". Новая сессия; предыдущую можно продолжить через /resume");
    modelCommands.applySessionModel(session);
  }

  /**
   * {@code /providers}: the configured providers with their protocol, model, key, source and
   * availability.
   *
   * @param session CLI state with the active provider
   */
  public void providers(SessionState session) {
    PrintWriter writer = terminal.writer();
    tablePrinter.print(writer, definitionsQuery.execute(providerMapper.toAllDefinitionsCriteria()),
        listProvidersQuery.execute(mapper.toListProvidersCriteria(session)),
        session.getProvider());
    writer.println("Сменить: /provider <id>. Добавить и изменить: harness providers add|edit");
    writer.flush();
  }

  /**
   * Ids of the providers, to complete {@code /provider <id>}.
   *
   * @param session CLI state
   * @return provider ids
   */
  public List<String> completions(SessionState session) {
    return listProvidersQuery.execute(mapper.toListProvidersCriteria(session)).stream()
        .map(provider -> provider.provider().value())
        .toList();
  }

  private void list(SessionState session) {
    List<ProviderSummaryResult> providers =
        listProvidersQuery.execute(mapper.toListProvidersCriteria(session));
    PrintWriter writer = terminal.writer();
    writer.printf(Locale.ROOT, ROW, "  ", "ПРОВАЙДЕР", "СТАТУС", "МОДЕЛЬ ПО УМОЛЧАНИЮ");
    for (ProviderSummaryResult provider : providers) {
      writer.printf(Locale.ROOT, ROW, provider.active() ? "* " : "  ",
          provider.provider().value(),
          provider.available() ? "доступен" : "недоступен", provider.defaultModel());
    }
    writer.println("Сменить: /provider <имя> (начинает новую сессию)");
    writer.flush();
  }

  private void println(String text) {
    terminal.writer().println(text);
    terminal.writer().flush();
  }
}
