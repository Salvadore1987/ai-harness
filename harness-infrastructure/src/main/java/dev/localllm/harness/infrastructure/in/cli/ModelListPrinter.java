package dev.localllm.harness.infrastructure.in.cli;

import java.io.PrintWriter;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

import org.jline.terminal.Terminal;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.dto.result.ModelSummaryResult;
import dev.localllm.harness.application.dto.result.RunningModelResult;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.port.in.ListModelsQuery;
import dev.localllm.harness.application.port.in.ListRunningModelsQuery;
import dev.localllm.harness.infrastructure.in.cli.mapper.ReplCliMapper;

/**
 * Prints the installed and the loaded models as tables; shared by the slash commands
 * {@code /list}, {@code /ps}, {@code /model} and the subcommands {@code harness list} and
 * {@code harness ps}.
 */
@Component
public class ModelListPrinter {

  private static final String MARK = "* ";
  private static final String NO_MARK = "  ";
  private static final String UNKNOWN = "—";
  private static final double GIGABYTE = 1e9;
  private static final double MEGABYTE = 1e6;
  private static final int PERCENT = 100;
  private static final int FOREVER_DAYS = 365;
  private static final int HOURS_SHOWN_UP_TO_DAYS = 2;

  private final ListModelsQuery listModelsQuery;
  private final ListRunningModelsQuery listRunningModelsQuery;
  private final ReplCliMapper mapper;
  private final Terminal terminal;
  private final Clock clock;

  /**
   * Creates the printer.
   *
   * @param listModelsQuery installed models
   * @param listRunningModelsQuery loaded models
   * @param mapper builds the list criteria
   * @param terminal terminal to print to
   * @param clock current time for the unload countdown
   */
  public ModelListPrinter(
      ListModelsQuery listModelsQuery,
      ListRunningModelsQuery listRunningModelsQuery,
      ReplCliMapper mapper,
      Terminal terminal,
      Clock clock) {
    this.listModelsQuery = listModelsQuery;
    this.listRunningModelsQuery = listRunningModelsQuery;
    this.mapper = mapper;
    this.terminal = terminal;
    this.clock = clock;
  }

  /**
   * Prints the installed models of a provider with their size, capabilities and, if
   * loaded, the process serving them.
   *
   * @param provider provider whose models are listed
   * @param namePrefix name prefix, empty for all models
   * @param current model marked with {@code *}
   */
  public void printInstalled(ProviderId provider, String namePrefix, String current) {
    List<ModelSummaryResult> models =
        listModelsQuery.execute(mapper.toListModelsCriteria(provider, namePrefix));
    PrintWriter writer = terminal.writer();
    if (models.isEmpty()) {
      writer.println(emptyListMessage(provider, namePrefix, current));
    } else {
      TextTable table = new TextTable(List.of(
          TextTable.Column.left("МОДЕЛЬ"),
          TextTable.Column.right("ПАРАМ."),
          TextTable.Column.left("КВАНТ."),
          TextTable.Column.right("PID"),
          TextTable.Column.left("ВОЗМОЖНОСТИ")));
      for (ModelSummaryResult model : models) {
        table.addRow(model.name(), model.parameterSize(), model.quantization(),
            pid(model.pid()), capabilities(model));
      }
      List<String> lines = table.lines();
      writer.println(NO_MARK + lines.getFirst());
      for (int i = 0; i < models.size(); i++) {
        String mark = models.get(i).name().equals(current) ? MARK : NO_MARK;
        writer.println(mark + lines.get(i + 1));
      }
    }
    writer.flush();
  }

  /**
   * Prints the models loaded into memory with their process, footprint, context and unload time.
   *
   * @param namePrefix name prefix, empty for all loaded models
   */
  public void printRunning(String namePrefix) {
    List<RunningModelResult> models =
        listRunningModelsQuery.execute(mapper.toListRunningModelsCriteria(namePrefix));
    PrintWriter writer = terminal.writer();
    if (models.isEmpty()) {
      writer.println("Нет загруженных моделей: Ollama загрузит модель при первом запросе");
    } else {
      TextTable table = new TextTable(List.of(
          TextTable.Column.left("МОДЕЛЬ"),
          TextTable.Column.right("PID"),
          TextTable.Column.right("РАЗМЕР"),
          TextTable.Column.left("ПРОЦЕССОР"),
          TextTable.Column.right("КОНТЕКСТ"),
          TextTable.Column.left("ВЫГРУЗКА")));
      Instant now = clock.instant();
      for (RunningModelResult model : models) {
        Integer context = model.contextLength();
        table.addRow(model.name(), pid(model.pid()), size(model.sizeBytes()),
            processor(model.sizeBytes(), model.vramBytes()),
            context == null ? UNKNOWN : context.toString(),
            until(model.expiresAt(), now));
      }
      table.lines().forEach(writer::println);
    }
    writer.flush();
  }

  private static String emptyListMessage(ProviderId provider, String namePrefix, String current) {
    if (!namePrefix.isEmpty()) {
      return "Нет моделей с префиксом " + namePrefix;
    }
    if (ProviderId.OLLAMA.equals(provider)) {
      return "Нет установленных моделей. Выполните: ollama pull " + current;
    }
    if (ProviderId.ANTHROPIC.equals(provider)) {
      return "API Anthropic не вернул ни одной модели";
    }
    return "Провайдер " + provider + " не вернул ни одной модели";
  }

  private static String capabilities(ModelSummaryResult model) {
    String thinking = model.thinkingSupported() ? "thinking" : "";
    String tools = model.toolsSupported() ? "tools" : "";
    return (thinking + " " + tools).strip();
  }

  private static String pid(@Nullable Long pid) {
    return pid == null ? UNKNOWN : pid.toString();
  }

  static String size(long bytes) {
    if (bytes >= GIGABYTE) {
      return String.format(Locale.ROOT, bytes >= 10 * GIGABYTE ? "%.0f GB" : "%.1f GB",
          bytes / GIGABYTE);
    }
    return String.format(Locale.ROOT, "%.0f MB", bytes / MEGABYTE);
  }

  static String processor(long sizeBytes, long vramBytes) {
    if (sizeBytes <= 0) {
      return UNKNOWN;
    }
    long gpu = Math.round(vramBytes * (double) PERCENT / sizeBytes);
    if (gpu >= PERCENT) {
      return "100% GPU";
    }
    if (gpu <= 0) {
      return "100% CPU";
    }
    return (PERCENT - gpu) + "%/" + gpu + "% CPU/GPU";
  }

  static String until(@Nullable Instant expiresAt, Instant now) {
    if (expiresAt == null) {
      return UNKNOWN;
    }
    Duration left = Duration.between(now, expiresAt);
    if (left.isNegative() || left.isZero()) {
      return "выгружается";
    }
    if (left.toDays() >= FOREVER_DAYS) {
      return "бессрочно";
    }
    if (left.toMinutes() < 1) {
      return "меньше чем через минуту";
    }
    if (left.toHours() < 1) {
      return "через " + left.toMinutes() + " мин";
    }
    if (left.toDays() < HOURS_SHOWN_UP_TO_DAYS) {
      return "через " + left.toHours() + " ч " + left.toMinutesPart() + " мин";
    }
    return "через " + left.toDays() + " дн";
  }
}
