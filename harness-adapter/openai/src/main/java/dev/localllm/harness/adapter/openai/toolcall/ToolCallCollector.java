package dev.localllm.harness.adapter.openai.toolcall;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import org.jspecify.annotations.Nullable;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolSpec;

/**
 * Collects the {@code tool_calls} of one streamed answer. The fragments of a call share its
 * {@code index}: the first usually brings the id and the name, the following ones parts of the
 * arguments, and the calls of an answer may arrive interleaved.
 *
 * <p>The arguments are parsed strictly once the answer is complete. If one call of the answer
 * cannot be read or does not match its schema, no call is returned: the model is told what was
 * wrong and repeats the calls, instead of the harness running part of them.
 */
public final class ToolCallCollector {

  private static final String NO_ARGUMENTS = "{}";

  private final Map<String, ToolSpec> tools = new LinkedHashMap<>();
  private final Map<Long, Fragments> calls = new TreeMap<>();
  private final ToolArgumentsValidator validator;

  /**
   * Creates a collector for one answer.
   *
   * @param tools tools offered in the request
   * @param validator checks the arguments against the schema
   */
  public ToolCallCollector(List<ToolSpec> tools, ToolArgumentsValidator validator) {
    tools.forEach(tool -> this.tools.put(tool.name(), tool));
    this.validator = validator;
  }

  /**
   * Adds a fragment of a call.
   *
   * @param index position of the call in the answer
   * @param id identifier of the call, {@code null} if this fragment does not carry it
   * @param name tool name, {@code null} if this fragment does not carry it
   * @param arguments next part of the arguments JSON, {@code null} if none
   */
  public void append(long index, @Nullable String id, @Nullable String name,
      @Nullable String arguments) {
    Fragments call = calls.computeIfAbsent(index, ignored -> new Fragments());
    if (id != null && !id.isEmpty()) {
      call.id = id;
    }
    // The name comes whole; some APIs repeat it in every fragment of the call.
    if (name != null && !name.isEmpty() && call.name == null) {
      call.name = name;
    }
    if (arguments != null) {
      call.arguments.append(arguments);
    }
  }

  /**
   * Whether the answer contains a tool call.
   *
   * @return {@code true} once a fragment arrived
   */
  public boolean hasCalls() {
    return !calls.isEmpty();
  }

  /**
   * Reads and checks every collected call, in the order of their indexes.
   *
   * @return the calls, or none with the reason if one of them is invalid
   */
  public CollectedToolCalls finish() {
    List<ToolCall> result = new ArrayList<>(calls.size());
    for (Fragments call : calls.values()) {
      String name = call.name;
      if (name == null) {
        return new CollectedToolCalls(List.of(), "a tool call has no tool name");
      }
      String arguments = call.arguments.toString().isBlank()
          ? NO_ARGUMENTS : call.arguments.toString();
      Optional<String> problem = findProblem(name, arguments);
      if (problem.isPresent()) {
        return new CollectedToolCalls(List.of(),
            "the input of tool " + name + " is invalid: " + problem.get());
      }
      String id = call.id;
      result.add(new ToolCall(id == null ? ToolCall.newId() : id, name, arguments));
    }
    return new CollectedToolCalls(result, null);
  }

  private Optional<String> findProblem(String name, String arguments) {
    JsonNode parsed;
    try {
      parsed = JsonMapper.shared().readTree(arguments);
    } catch (JacksonException e) {
      return Optional.of("not valid JSON (" + e.getOriginalMessage() + ")");
    }
    if (parsed == null || !parsed.isObject()) {
      return Optional.of("the input is not a JSON object");
    }
    ToolSpec tool = tools.get(name);
    // An unknown tool is answered by the agent loop, which lists the available ones.
    return tool == null ? Optional.empty() : validator.findProblem(tool, parsed);
  }

  /** Fragments of one call; written by one thread at a time. */
  private static final class Fragments {
    private @Nullable String id;
    private @Nullable String name;
    private final StringBuilder arguments = new StringBuilder();
  }
}
