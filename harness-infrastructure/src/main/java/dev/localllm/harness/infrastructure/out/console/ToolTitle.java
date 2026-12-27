package dev.localllm.harness.infrastructure.out.console;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import org.jline.utils.AttributedString;
import org.jline.utils.AttributedStringBuilder;
import org.jline.utils.AttributedStyle;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.port.in.CreateAgentUseCase;
import dev.localllm.harness.application.port.in.RunSubAgentUseCase;
import dev.localllm.harness.application.port.out.ApprovalPort;

/** Names a tool call for a person: what is done and to what, for example {@code Чтение A.java}. */
public final class ToolTitle {

  private static final JsonMapper JSON = JsonMapper.shared();
  private static final String MCP_PREFIX = "mcp__";
  private static final Map<String, String> NAMES = Map.ofEntries(
      Map.entry("read_file", "Чтение"),
      Map.entry("list_dir", "Чтение"),
      Map.entry("write_file", "Запись"),
      Map.entry("save_answer", "Запись"),
      Map.entry("edit_file", "Правка"),
      Map.entry("run_command", "Команда"),
      Map.entry("glob", "Поиск"),
      Map.entry("grep", "Поиск"),
      Map.entry("http_fetch", "Загрузка"),
      Map.entry("memory_save", "Память"),
      Map.entry("memory_forget", "Память"),
      Map.entry("skill", "Навык"),
      Map.entry("knowledge_search", "База знаний"),
      Map.entry("agent_run", "Агент"),
      Map.entry("agent_create", "Агент"),
      Map.entry("present_plan", "План"),
      Map.entry("chat_create", "Чат"),
      Map.entry("workflow_outcome", "Исход"),
      Map.entry(ToolCall.PARSE_ERROR, "Вызов инструмента"));
  /** Arguments that say what a call is about, in order of preference. */
  private static final List<String> MAIN_ARGUMENTS =
      List.of("command", "pattern", "url", "query", "path", "name");

  private ToolTitle() {
  }

  /**
   * Names a tool.
   *
   * @param tool name the model calls it by
   * @return Russian name of a built-in tool, {@code server · tool} for a tool of an MCP server
   */
  public static String name(String tool) {
    if (tool.startsWith(MCP_PREFIX)) {
      return ConsoleText.visible(
          tool.substring(MCP_PREFIX.length()).replaceFirst("__", " · "));
    }
    return NAMES.getOrDefault(tool, ConsoleText.visible(tool));
  }

  /** The name in bold and the main argument, in one line. */
  static AttributedString of(ToolCall call) {
    String argument = ConsoleText.visible(argument(call).replaceAll("\\s+", " ").strip());
    AttributedStringBuilder title = new AttributedStringBuilder()
        .append(name(call.name()), AttributedStyle.DEFAULT.bold());
    return (argument.isEmpty() ? title : title.append(" ").append(argument))
        .toAttributedString();
  }

  private static String argument(ToolCall call) {
    // The question shows the plan itself.
    if (ApprovalPort.PRESENT_PLAN_TOOL.equals(call.name())) {
      return "";
    }
    JsonNode arguments;
    try {
      arguments = JSON.readTree(call.argumentsJson());
    } catch (JacksonException e) {
      return call.argumentsJson();
    }
    String agent = arguments.path("agent").asString("");
    if (RunSubAgentUseCase.TOOL_NAME.equals(call.name()) && !agent.isBlank()) {
      return agent + ": " + arguments.path("task").asString("");
    }
    if (CreateAgentUseCase.TOOL_NAME.equals(call.name())) {
      return arguments.path("definition").path("name").asString("");
    }
    return MAIN_ARGUMENTS.stream().map(arguments::get).filter(Objects::nonNull)
        .flatMap(value -> text(value).stream()).findFirst()
        .or(() -> arguments.valueStream().flatMap(value -> text(value).stream()).findFirst())
        .orElse("");
  }

  private static Optional<String> text(JsonNode value) {
    return value.isString() && !value.asString().isBlank()
        ? Optional.of(value.asString()) : Optional.empty();
  }
}
