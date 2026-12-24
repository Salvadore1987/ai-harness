package dev.localllm.harness.infrastructure.out.export;

import java.nio.file.Path;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.model.MemoryDocument;
import dev.localllm.harness.application.model.MemoryEntry;
import dev.localllm.harness.application.model.MemoryScope;
import dev.localllm.harness.application.port.out.MemoryRendererPort;

/**
 * Writes the long-term memory as Markdown: a section for the global entries and one per
 * project, each entry with its short id and the time of its last change.
 */
@Component
public class MarkdownMemoryAdapter implements MemoryRendererPort {

  private static final String TIME_PATTERN = "yyyy-MM-dd HH:mm";

  private final DateTimeFormatter timeFormat;

  /**
   * Creates the adapter writing times in the zone of the machine.
   */
  @Autowired
  public MarkdownMemoryAdapter() {
    this(ZoneId.systemDefault());
  }

  MarkdownMemoryAdapter(ZoneId zone) {
    this.timeFormat = DateTimeFormatter.ofPattern(TIME_PATTERN, Locale.ROOT).withZone(zone);
  }

  @Override
  public String render(MemoryDocument document) {
    List<String> blocks = new ArrayList<>();
    blocks.add("# Память");
    blocks.add(metadata(document));
    if (document.entries().isEmpty()) {
      blocks.add("Записей нет.");
    }
    for (Map.Entry<String, List<MemoryEntry>> section : sections(document).entrySet()) {
      blocks.add("## " + section.getKey());
      blocks.add(String.join("\n", section.getValue().stream().map(this::item).toList()));
    }
    return String.join("\n\n", blocks) + "\n";
  }

  private String metadata(MemoryDocument document) {
    return String.join("\n",
        "| | |",
        "|---|---|",
        "| Состав | " + contents(document.project()) + " |",
        "| Записей | " + document.entries().size() + " |",
        "| Экспорт | " + timeFormat.format(document.exportedAt()) + " |");
  }

  private static String contents(@Nullable Path project) {
    return project == null ? "вся память" : "общая и проекта `" + project + "`";
  }

  private static Map<String, List<MemoryEntry>> sections(MemoryDocument document) {
    Map<String, List<MemoryEntry>> sections = new LinkedHashMap<>();
    for (MemoryEntry entry : document.entries()) {
      sections.computeIfAbsent(title(entry), key -> new ArrayList<>()).add(entry);
    }
    return sections;
  }

  private static String title(MemoryEntry entry) {
    String project = "`" + Objects.toString(entry.project(), "") + "`";
    boolean global = entry.scope() == MemoryScope.GLOBAL;
    if (entry.agent() != null) {
      return "Агент `" + entry.agent() + "`" + (global ? "" : ", проект " + project);
    }
    return global ? "Общая" : "Проект " + project;
  }

  private String item(MemoryEntry entry) {
    String text = entry.text().strip().replace("\n", "\n  ");
    return "- " + text + " _(" + entry.id().shortId() + ", "
        + timeFormat.format(entry.updatedAt()) + ")_";
  }
}
