package dev.localllm.harness.infrastructure.out.tools;

import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import dev.localllm.harness.application.model.AgentFile;
import dev.localllm.harness.application.model.ApprovalRequest;
import dev.localllm.harness.application.model.ToolCall;

/**
 * Shows what {@code write_file}, {@code edit_file} and {@code agent_create} are going to change,
 * for the question before the call.
 */
public final class EditPreview {

  private static final JsonMapper JSON = JsonMapper.shared();
  private static final String WRITE_TOOL = "write_file";

  private EditPreview() {
  }

  /**
   * Builds the diff of a call that has not run yet.
   *
   * @param request the question about the call
   * @return unified diff, empty text if no line changes; nothing for other tools and for a call
   *     that cannot succeed. The diff of a new agent starts with the path of its file, which the
   *     arguments of the call do not have
   */
  public static Optional<String> diff(ApprovalRequest request) {
    AgentFile agent = request.agentFile();
    return agent == null ? diff(request.call(), request.workingDirectory())
        : Optional.of("+++ " + agent.file() + "\n" + TextDiff.unified("", agent.text()));
  }

  private static Optional<String> diff(ToolCall call, Path workingDirectory) {
    boolean write = WRITE_TOOL.equals(call.name());
    if (!write && !EditDiff.TOOL_NAME.equals(call.name())) {
      return Optional.empty();
    }
    try {
      JsonNode arguments = JSON.readTree(call.argumentsJson());
      String path = arguments.required("path").asString();
      Path file = workingDirectory.resolve(path).normalize();
      String before = write && !Files.exists(file) ? "" : FileTools.readText(file, path);
      String after = write ? arguments.required("content").asString()
          : FileTools.replaceUnique(before, arguments.required("oldText").asString(),
              arguments.required("newText").asString(), path);
      return Optional.of(TextDiff.unified(before, after));
    } catch (JacksonException | IllegalArgumentException | UncheckedIOException e) {
      return Optional.empty();
    }
  }
}
