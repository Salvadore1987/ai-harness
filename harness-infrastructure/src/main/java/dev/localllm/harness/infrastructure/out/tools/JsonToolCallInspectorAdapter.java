package dev.localllm.harness.infrastructure.out.tools;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Optional;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import dev.localllm.harness.application.model.AgentTask;
import dev.localllm.harness.application.model.FileLocation;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.port.in.SaveAnswerUseCase;
import dev.localllm.harness.application.port.out.ToolCallInspectorPort;

/**
 * Reads the JSON arguments of the calls and resolves paths the way the tools do, then follows
 * the symbolic links: a link in the project may lead out of it.
 */
@Component
public class JsonToolCallInspectorAdapter implements ToolCallInspectorPort {

  private static final JsonMapper JSON = JsonMapper.shared();
  private static final Path SETTINGS = Path.of(".harness", "settings.json");

  @Override
  public Optional<String> command(ToolCall call) {
    return Optional.ofNullable(argument(call, "command"));
  }

  @Override
  public Optional<String> plan(ToolCall call) {
    return Optional.ofNullable(argument(call, "plan"));
  }

  @Override
  public Optional<String> outcome(ToolCall call) {
    return Optional.ofNullable(argument(call, "outcome"));
  }

  @Override
  public Optional<AgentTask> agentTask(ToolCall call) {
    String agent = argument(call, "agent");
    String task = argument(call, "task");
    return agent == null || task == null || task.isBlank()
        ? Optional.empty() : Optional.of(new AgentTask(agent.strip(), task));
  }

  @Override
  public FileLocation location(ToolCall call, Path workingDirectory) {
    String path = argument(call, "path");
    if (SaveAnswerUseCase.TOOL_NAME.equals(call.name())) {
      // The tool strips the path and has a default file in the working directory.
      path = path == null ? "" : path.strip();
    }
    if (path == null) {
      return FileLocation.OUTSIDE;
    }
    try {
      Path project = workingDirectory.toAbsolutePath().normalize();
      Path file = project.resolve(path).normalize();
      Path realProject = project.toRealPath();
      Path realFile = realPath(file);
      if (realFile == null) {
        return FileLocation.OUTSIDE;
      }
      if (isSettings(file, realFile, project)) {
        return FileLocation.PERMISSION_SETTINGS;
      }
      return realFile.startsWith(realProject) ? FileLocation.PROJECT : FileLocation.OUTSIDE;
    } catch (IOException | InvalidPathException e) {
      return FileLocation.OUTSIDE;
    }
  }

  /** The settings may be a link, or be reached through one. */
  private static boolean isSettings(Path file, Path realFile, Path project) throws IOException {
    Path settings = project.resolve(SETTINGS);
    return same(file, settings) || same(realFile, realPath(settings));
  }

  /** Real path of a file that may not exist yet; {@code null} for a link that leads nowhere. */
  private static @Nullable Path realPath(Path file) throws IOException {
    Path existing = file;
    while (!Files.exists(existing, LinkOption.NOFOLLOW_LINKS)) {
      existing = existing.getParent();
      if (existing == null) {
        return null;
      }
    }
    if (!Files.exists(existing)) {
      return null;
    }
    return existing.toRealPath().resolve(existing.relativize(file)).normalize();
  }

  /** File names ignore the case on macOS. */
  private static boolean same(Path first, @Nullable Path second) {
    return second != null && first.toString().equalsIgnoreCase(second.toString());
  }

  private static @Nullable String argument(ToolCall call, String name) {
    try {
      JsonNode value = JSON.readTree(call.argumentsJson()).get(name);
      return value == null || value.isNull() ? null : value.asString();
    } catch (JacksonException e) {
      return null;
    }
  }
}
