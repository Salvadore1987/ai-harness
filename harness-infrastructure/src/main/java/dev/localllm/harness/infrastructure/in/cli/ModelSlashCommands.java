package dev.localllm.harness.infrastructure.in.cli;

import java.util.Locale;

import org.jline.terminal.Terminal;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.dto.result.ModelSummaryResult;
import dev.localllm.harness.application.dto.result.StoppedModelResult;
import dev.localllm.harness.application.dto.result.ThinkingToggleResult;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.port.in.ListProvidersQuery;
import dev.localllm.harness.application.port.in.StopModelUseCase;
import dev.localllm.harness.application.port.in.SwitchModelUseCase;
import dev.localllm.harness.application.port.in.ToggleThinkingUseCase;
import dev.localllm.harness.infrastructure.in.cli.mapper.ReplCliMapper;
import dev.localllm.harness.infrastructure.in.shared.SessionMode;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

/**
 * Slash commands about the model: {@code /model}, {@code /list}, {@code /ps}, {@code /stop} and
 * {@code /think}.
 */
@Component
public class ModelSlashCommands {

  private final SwitchModelUseCase switchModelUseCase;
  private final StopModelUseCase stopModelUseCase;
  private final ToggleThinkingUseCase toggleThinkingUseCase;
  private final ListProvidersQuery listProvidersQuery;
  private final ModelListPrinter modelListPrinter;
  private final ReplCliMapper mapper;
  private final Terminal terminal;

  /**
   * Creates the commands.
   *
   * @param switchModelUseCase validates the model for {@code /model}
   * @param stopModelUseCase unloads the model for {@code /stop}
   * @param toggleThinkingUseCase validates the thinking state for {@code /think}
   * @param listProvidersQuery tells the kind of the provider for {@code /ps} and {@code /stop}
   * @param modelListPrinter prints the installed and the loaded models
   * @param mapper builds commands from the CLI state
   * @param terminal terminal to print to
   */
  public ModelSlashCommands(
      SwitchModelUseCase switchModelUseCase,
      StopModelUseCase stopModelUseCase,
      ToggleThinkingUseCase toggleThinkingUseCase,
      ListProvidersQuery listProvidersQuery,
      ModelListPrinter modelListPrinter,
      ReplCliMapper mapper,
      Terminal terminal) {
    this.switchModelUseCase = switchModelUseCase;
    this.stopModelUseCase = stopModelUseCase;
    this.toggleThinkingUseCase = toggleThinkingUseCase;
    this.listProvidersQuery = listProvidersQuery;
    this.modelListPrinter = modelListPrinter;
    this.mapper = mapper;
    this.terminal = terminal;
  }

  /**
   * {@code /model [name]}: lists the installed models or switches to one.
   *
   * @param session CLI state
   * @param argument model tag, empty to list
   */
  public void model(SessionState session, String argument) {
    if (argument.isEmpty()) {
      modelListPrinter.printInstalled(session.getProvider(), "", session.getModel());
    } else {
      switchModel(session, argument);
    }
  }

  /**
   * Validates the model the session has just switched to, for example after {@code /resume},
   * and applies its capabilities.
   *
   * @param session CLI state with the provider and model to validate
   */
  public void applySessionModel(SessionState session) {
    switchModel(session, session.getModel());
  }

  /**
   * {@code /list [prefix]}: lists the installed models, marking the current one.
   *
   * @param session CLI state with the current model
   * @param argument name prefix, empty for all models
   */
  public void list(SessionState session, String argument) {
    modelListPrinter.printInstalled(session.getProvider(), argument, session.getModel());
  }

  /**
   * {@code /ps [prefix]}: lists the models loaded into memory by Ollama; other providers run
   * their models remotely.
   *
   * @param session CLI state with the current provider
   * @param argument name prefix, empty for all loaded models
   */
  public void ps(SessionState session, String argument) {
    if (runsModelsLocally(session, "/ps")) {
      modelListPrinter.printRunning(argument);
    }
  }

  /**
   * {@code /stop <name|pid>}: unloads a model from the memory of Ollama; the session keeps its
   * model, and the next request loads it again.
   *
   * @param session CLI state with the current provider and model
   * @param argument model tag or process identifier
   */
  public void stop(SessionState session, String argument) {
    if (!runsModelsLocally(session, "/stop")) {
      return;
    }
    if (argument.isEmpty()) {
      println("Использование: /stop <имя|PID>. Загруженные модели: /ps");
      return;
    }
    StoppedModelResult stopped = stopModelUseCase.execute(mapper.toStopModelCommand(argument));
    String process = stopped.pid() == null ? "" : " (PID " + stopped.pid() + ")";
    String notice = stopped.name().equals(session.getModel())
        ? ". Это модель сессии: следующий запрос загрузит её снова" : "";
    println("Модель остановлена: " + stopped.name() + process + notice);
  }

  /**
   * {@code /think [on|off]}: shows or changes the thinking mode.
   *
   * @param session CLI state
   * @param argument {@code on}, {@code off} or empty to show the state
   */
  public void think(SessionState session, String argument) {
    if (argument.isEmpty()) {
      println("Режим размышлений: " + (session.isThinkingEnabled() ? "on" : "off"));
      return;
    }
    String state = argument.toLowerCase(Locale.ROOT);
    if (!"on".equals(state) && !"off".equals(state)) {
      println("Использование: /think on|off");
      return;
    }
    ThinkingToggleResult result = toggleThinkingUseCase.execute(
        mapper.toToggleThinkingCommand(session, "on".equals(state)));
    session.setThinkingEnabled(result.enabled());
    println("Режим размышлений: " + (result.enabled() ? "on" : "off"));
  }

  private boolean runsModelsLocally(SessionState session, String command) {
    if (ProviderId.OLLAMA.equals(session.getProvider())) {
      return true;
    }
    boolean claudeCode = listProvidersQuery.execute(mapper.toListProvidersCriteria(session))
        .stream()
        .anyMatch(provider -> provider.provider().equals(session.getProvider())
            && provider.kind() == ProviderKind.CLAUDE_CODE);
    println(command + " не поддерживается провайдером " + session.getProvider().value()
        + (claudeCode
            ? ": модель запускает Claude Code (claude), локально harness моделей не загружает"
            : ": модели работают на стороне API"));
    return false;
  }

  private void switchModel(SessionState session, String model) {
    ModelSummaryResult selected =
        switchModelUseCase.execute(mapper.toSwitchModelCommand(session, model));
    boolean thinkingDisabled = session.applyModel(selected);
    StringBuilder notice = new StringBuilder();
    if (thinkingDisabled) {
      notice.append(" (модель не поддерживает размышления — режим выключен)");
    }
    if (session.getMode() != SessionMode.CHAT && !session.isToolsSupported()) {
      session.setMode(SessionMode.CHAT);
      notice.append(" (модель не поддерживает инструменты — режим chat)");
    } else if (session.getMode() == SessionMode.CHAT
        && session.defaultMode() != SessionMode.CHAT) {
      session.setMode(session.defaultMode());
      notice.append(" (модель поддерживает инструменты — режим manual)");
    }
    println("Модель: " + selected.name() + notice);
  }

  private void println(String text) {
    terminal.writer().println(text);
    terminal.writer().flush();
  }
}
