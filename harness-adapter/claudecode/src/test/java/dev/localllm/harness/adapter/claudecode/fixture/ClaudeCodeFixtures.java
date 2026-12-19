package dev.localllm.harness.adapter.claudecode.fixture;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The stream-json fixtures of the spike, split into what {@code claude} printed after each line
 * of its stdin.
 */
public final class ClaudeCodeFixtures {

  /** Placeholder for the request id the fake {@code claude} echoes. */
  public static final String REQUEST_ID = "__REQ__";

  private static final JsonMapper JSON = JsonMapper.builder().build();

  private ClaudeCodeFixtures() {
  }

  /**
   * Lines of a fixture.
   *
   * @param name file name without {@code .jsonl}
   * @return stdout lines
   */
  public static List<String> lines(String name) {
    return read(name + ".jsonl");
  }

  /**
   * Splits a fixture by the lines of its stdin: a user message ends with its {@code result}, or
   * before the answer to an {@code interrupt} that follows it; a control request ends with its
   * answer, or with the {@code result} of the interrupted turn. Request ids of control responses
   * become {@link #REQUEST_ID}.
   *
   * @param name file name without {@code .jsonl}
   * @return one segment per stdin line, lines joined with line breaks
   */
  public static List<String> segments(String name) {
    List<String> out = lines(name);
    List<String> in = read(name + ".stdin.jsonl");
    List<String> segments = new ArrayList<>();
    int position = 0;
    for (int index = 0; index < in.size(); index++) {
      JsonNode line = JSON.readTree(in.get(index));
      boolean interruptFollows = index + 1 < in.size()
          && "interrupt".equals(JSON.readTree(in.get(index + 1)).path("request")
              .path("subtype").asString(""));
      int end;
      if ("user".equals(line.path("type").asString(""))) {
        end = interruptFollows ? indexOf(out, position, "control_response")
            : indexOf(out, position, "result") + 1;
      } else if ("interrupt".equals(line.path("request").path("subtype").asString(""))) {
        end = indexOf(out, position, "result") + 1;
      } else {
        end = indexOf(out, position, "control_response") + 1;
      }
      segments.add(String.join("\n", out.subList(position, end).stream()
          .map(ClaudeCodeFixtures::placeholderId).toList()));
      position = end;
    }
    return segments;
  }

  private static int indexOf(List<String> lines, int from, String type) {
    for (int index = from; index < lines.size(); index++) {
      if (type.equals(JSON.readTree(lines.get(index)).path("type").asString(""))) {
        return index;
      }
    }
    throw new IllegalStateException("No " + type + " after line " + from);
  }

  private static String placeholderId(String line) {
    return line.contains("\"control_response\"")
        ? line.replaceFirst("\"request_id\":\\s*\"[^\"]*\"",
            "\"request_id\":\"" + REQUEST_ID + "\"")
        : line;
  }

  private static List<String> read(String file) {
    try (InputStream stream =
        ClaudeCodeFixtures.class.getResourceAsStream("/claude-code/" + file)) {
      if (stream == null) {
        throw new IllegalArgumentException("No fixture " + file);
      }
      return new String(stream.readAllBytes(), StandardCharsets.UTF_8).lines()
          .filter(line -> !line.isBlank()).toList();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
