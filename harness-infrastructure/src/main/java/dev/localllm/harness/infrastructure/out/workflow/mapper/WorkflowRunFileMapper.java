package dev.localllm.harness.infrastructure.out.workflow.mapper;

import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;

import org.mapstruct.InjectionStrategy;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import dev.localllm.harness.application.model.NodeEvent;
import dev.localllm.harness.application.model.NodeState;
import dev.localllm.harness.application.model.StoredAgent;
import dev.localllm.harness.application.model.WorkflowRun;
import dev.localllm.harness.application.model.WorkflowRunId;
import dev.localllm.harness.infrastructure.out.workflow.dto.WorkflowRunEventLine;
import dev.localllm.harness.infrastructure.out.workflow.dto.WorkflowRunFile;
import dev.localllm.harness.infrastructure.out.workflow.dto.WorkflowRunFileAgent;
import dev.localllm.harness.infrastructure.out.workflow.dto.WorkflowRunFileNode;

/**
 * Converts workflow runs to their files and back.
 */
@Mapper(imports = Map.class, uses = WorkflowFileMapper.class,
    injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface WorkflowRunFileMapper {

  /**
   * Builds the content of a snapshot.
   *
   * @param run the run
   * @return content of its file
   */
  @Mapping(target = "cwd", source = "workingDirectory")
  WorkflowRunFile toFile(WorkflowRun run);

  /**
   * Reads a snapshot.
   *
   * @param file content of the file
   * @return the run
   */
  @Mapping(target = "workingDirectory", source = "cwd")
  @Mapping(target = "agents", source = "agents", defaultExpression = "java(Map.of())")
  WorkflowRun toRun(WorkflowRunFile file);

  /**
   * Reads the copy of an agent.
   *
   * @param agent its entry
   * @return the agent
   */
  @Mapping(target = "error", ignore = true)
  StoredAgent toAgent(WorkflowRunFileAgent agent);

  /**
   * Reads the state of a node.
   *
   * @param node its entry
   * @return the state
   */
  // MapStruct takes the methods that return the next state for setters.
  @Mapping(target = "asking", ignore = true)
  @Mapping(target = "completed", ignore = true)
  @Mapping(target = "passed", ignore = true)
  NodeState toState(WorkflowRunFileNode node);

  /**
   * Builds a line of the feed.
   *
   * @param event the event
   * @return the line
   */
  WorkflowRunEventLine toLine(NodeEvent event);

  /**
   * Reads a line of the feed.
   *
   * @param line the line
   * @return the event
   */
  NodeEvent toEvent(WorkflowRunEventLine line);

  /**
   * Writes an id.
   *
   * @param id the id
   * @return its text
   */
  default String toText(WorkflowRunId id) {
    return id.toString();
  }

  /**
   * Reads an id.
   *
   * @param id its text
   * @return the id
   */
  default WorkflowRunId toRunId(String id) {
    return new WorkflowRunId(UUID.fromString(id));
  }

  /**
   * Writes a directory.
   *
   * @param directory the directory
   * @return its path
   */
  default String toText(Path directory) {
    return directory.toString();
  }

  /**
   * Reads a directory.
   *
   * @param path its path
   * @return the directory
   */
  default Path toPath(String path) {
    return Path.of(path);
  }
}
