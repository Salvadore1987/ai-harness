package dev.localllm.harness.infrastructure.out.export;

import java.nio.file.Path;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.AgentProblem;
import dev.localllm.harness.application.model.AgentsDocument;
import dev.localllm.harness.application.model.StoredAgent;
import dev.localllm.harness.application.model.WorkflowScope;
import dev.localllm.harness.application.port.out.AgentsRendererPort;
import dev.localllm.harness.infrastructure.in.shared.AgentProblemTexts;
import dev.localllm.harness.infrastructure.out.agents.mapper.AgentFileMapper;

/**
 * Describes agents as Markdown: a table of all of them, then a section with the role of each.
 */
@Component
public class MarkdownAgentsAdapter implements AgentsRendererPort {

  private static final Pattern BACKTICKS = Pattern.compile("`{3,}");

  private final AgentFileMapper mapper;
  private final DateTimeFormatter timeFormat;

  /**
   * Creates the adapter writing times in the zone of the machine.
   *
   * @param mapper names the values as an agent file does
   */
  @Autowired
  public MarkdownAgentsAdapter(AgentFileMapper mapper) {
    this(mapper, ZoneId.systemDefault());
  }

  MarkdownAgentsAdapter(AgentFileMapper mapper, ZoneId zone) {
    this.mapper = mapper;
    this.timeFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT).withZone(zone);
  }

  @Override
  public String render(AgentsDocument document) {
    List<String> blocks = new ArrayList<>();
    blocks.add("# " + title(document.project()));
    blocks.add("Создано " + timeFormat.format(document.createdAt())
        + ". Документ только для чтения: harness его не импортирует.");
    List<String> table = new ArrayList<>(List.of(
        "| Имя | Область | Описание | Провайдер и модель | Thinking | Скиллы "
            + "| Режим разрешений | Память |",
        "|---|---|---|---|---|---|---|---|"));
    document.agents().forEach(entry -> table.add(row(entry.agent())));
    blocks.add(String.join("\n", table));
    document.agents().forEach(entry -> section(blocks, entry));
    return String.join("\n\n", blocks) + "\n";
  }

  private static String title(@Nullable Path project) {
    return project == null ? "Общие агенты"
        : "Агенты проекта " + Objects.requireNonNullElse(project.getFileName(), project);
  }

  private String row(StoredAgent stored) {
    AgentDefinition agent = stored.definition();
    List<String> cells = new ArrayList<>(List.of(stored.name(),
        stored.scope() == WorkflowScope.GLOBAL ? "общий" : "проекта"));
    if (agent == null) {
      cells.addAll(List.of("файл не читается", "", "", "", "", ""));
    } else {
      cells.addAll(List.of(agent.description(),
          (agent.provider() + " " + agent.model()).strip(),
          agent.thinking() ? "да" : "нет",
          String.join(", ", agent.skills()),
          Objects.requireNonNullElse(mapper.fromPermissionMode(agent.permissionMode()), ""),
          Objects.requireNonNullElse(mapper.fromMemoryScope(agent.memory()), "")));
    }
    return "| " + String.join(" | ", cells.stream().map(MarkdownAgentsAdapter::cell).toList())
        + " |";
  }

  private static String cell(String text) {
    String line = text.strip().replaceAll("\\s+", " ").replace("\\", "\\\\").replace("|", "\\|");
    return line.isEmpty() ? "—" : line;
  }

  private static void section(List<String> blocks, AgentsDocument.Entry entry) {
    StoredAgent stored = entry.agent();
    AgentDefinition agent = stored.definition();
    blocks.add("## " + stored.name());
    if (agent == null) {
      blocks.add("Файл не читается: " + stored.error());
      return;
    }
    if (!entry.problems().isEmpty()) {
      blocks.add("Проблемы:\n\n" + String.join("\n",
          entry.problems().stream().map(MarkdownAgentsAdapter::problem).toList()));
    }
    blocks.add(agent.systemPrompt().isBlank() ? "Роль не задана."
        : fenced(agent.systemPrompt().stripTrailing()));
  }

  private static String problem(AgentProblem problem) {
    return "- " + AgentProblemTexts.describe(problem)
        + (problem.blocking() ? "" : " — предупреждение");
  }

  /** The role is Markdown itself: its headings must not end up among those of the document. */
  private static String fenced(String text) {
    int longest = BACKTICKS.matcher(text).results()
        .mapToInt(match -> match.group().length()).max().orElse(2);
    String fence = "`".repeat(longest + 1);
    return fence + "markdown\n" + text + "\n" + fence;
  }
}
