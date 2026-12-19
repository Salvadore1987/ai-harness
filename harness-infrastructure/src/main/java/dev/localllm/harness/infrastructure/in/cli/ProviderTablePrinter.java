package dev.localllm.harness.infrastructure.in.cli;

import java.io.PrintWriter;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.dto.result.ProviderDefinitionResult;
import dev.localllm.harness.application.dto.result.ProviderSummaryResult;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ProviderSource;
import dev.localllm.harness.infrastructure.in.cli.TextTable.Column;

/**
 * Prints the configured providers: id, protocol, default model, the end of the key, where the
 * configuration comes from and whether the provider can be used. The key itself is never shown.
 */
@Component
public class ProviderTablePrinter {

  private static final String KEY_MASK = "••••";
  private static final String NONE = "—";

  /**
   * Prints the table.
   *
   * @param writer where to print
   * @param definitions configurations of the providers
   * @param summaries providers with their availability
   * @param active provider of the current session, marked with {@code *}; {@code null} for none
   */
  public void print(PrintWriter writer, List<ProviderDefinitionResult> definitions,
      List<ProviderSummaryResult> summaries, @Nullable ProviderId active) {
    Map<ProviderId, ProviderSummaryResult> byId = summaries.stream()
        .collect(Collectors.toMap(ProviderSummaryResult::provider, Function.identity()));
    TextTable table = new TextTable(List.of(Column.left(""), Column.left("ID"),
        Column.left("ВИД"), Column.left("МОДЕЛЬ"), Column.left("КЛЮЧ"),
        Column.left("ИСТОЧНИК"), Column.left("СТАТУС")));
    for (ProviderDefinitionResult definition : definitions) {
      ProviderSummaryResult summary = byId.get(definition.provider());
      table.addRow(definition.provider().equals(active) ? "*" : "",
          definition.provider().value(), kind(definition.kind()), definition.defaultModel(),
          key(definition), source(definition.source()),
          summary == null || !summary.available() ? "недоступен" : "доступен");
    }
    table.lines().forEach(writer::println);
    writer.flush();
  }

  /**
   * Short name of a protocol for people.
   *
   * @param kind protocol
   * @return name such as {@code openai}
   */
  static String kind(ProviderKind kind) {
    return switch (kind) {
      case OLLAMA -> "ollama";
      case ANTHROPIC -> "anthropic";
      case OPENAI_COMPATIBLE -> "openai";
      case CLAUDE_CODE -> "claude-code";
    };
  }

  private static String key(ProviderDefinitionResult definition) {
    if (!definition.hasKey()) {
      return NONE;
    }
    return KEY_MASK + definition.keyHint();
  }

  private static String source(ProviderSource source) {
    return switch (source) {
      case STORED -> "сохранён";
      case ENVIRONMENT -> "окружение";
    };
  }
}
