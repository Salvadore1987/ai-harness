package dev.localllm.harness.application.fixture;

import java.nio.file.Path;
import java.util.Optional;

import dev.localllm.harness.application.model.AgentTask;
import dev.localllm.harness.application.model.FileLocation;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.port.out.ToolCallInspectorPort;

/**
 * Takes the arguments text of a call as its command, plan
 * or outcome and finds every file in one location.
 */
public final class FakeToolCallInspectorPort implements ToolCallInspectorPort {

  private FileLocation location = FileLocation.PROJECT;

  /**
   * Moves all files.
   *
   * @param next where the files are from now on
   */
  public void locate(FileLocation next) {
    this.location = next;
  }

  @Override
  public Optional<String> command(ToolCall call) {
    return Optional.of(call.argumentsJson());
  }

  @Override
  public Optional<String> plan(ToolCall call) {
    return Optional.of(call.argumentsJson());
  }

  @Override
  public Optional<String> outcome(ToolCall call) {
    return Optional.of(call.argumentsJson());
  }

  /** Reads arguments written as {@code agent: task}. */
  @Override
  public Optional<AgentTask> agentTask(ToolCall call) {
    String[] parts = call.argumentsJson().split(": ", 2);
    return parts.length == 2
        ? Optional.of(new AgentTask(parts[0], parts[1])) : Optional.empty();
  }

  @Override
  public FileLocation location(ToolCall call, Path workingDirectory) {
    return location;
  }
}
