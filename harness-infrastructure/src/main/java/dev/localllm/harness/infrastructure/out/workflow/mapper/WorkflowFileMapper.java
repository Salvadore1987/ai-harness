package dev.localllm.harness.infrastructure.out.workflow.mapper;

import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;

import dev.localllm.harness.application.model.WorkflowDefinition;
import dev.localllm.harness.application.model.WorkflowNode;
import dev.localllm.harness.infrastructure.out.workflow.dto.WorkflowFile;
import dev.localllm.harness.infrastructure.out.workflow.dto.WorkflowFileNode;

/**
 * Converts workflow files to definitions and back.
 */
@Mapper(imports = {List.class, Map.class})
public interface WorkflowFileMapper {

  /**
   * Reads a workflow; missing nodes read as none.
   *
   * @param file content of the file with a name, each node with a type
   * @return the workflow
   */
  @Mapping(target = "nodes", source = "nodes", defaultExpression = "java(Map.of())")
  WorkflowDefinition toDefinition(WorkflowFile file);

  /**
   * Reads a node; missing tools and outcomes read as none.
   *
   * @param node the node with a type
   * @return the node of the model
   */
  @Mapping(target = "thinking", source = "thinking", defaultValue = "false")
  @Mapping(target = "tools", source = "tools", defaultExpression = "java(List.of())")
  @Mapping(target = "outcomes", source = "outcomes", defaultExpression = "java(Map.of())")
  WorkflowNode toNode(WorkflowFileNode node);

  /**
   * Builds the content of a file.
   *
   * @param definition the workflow
   * @return content of its file
   */
  WorkflowFile toFile(WorkflowDefinition definition);

  /**
   * Builds a node of a file.
   *
   * @param node the node
   * @return its entry
   */
  @Mapping(target = "thinking", source = "thinking", qualifiedByName = "onlyTrue")
  WorkflowFileNode toFileNode(WorkflowNode node);

  /**
   * Leaves the default value out of the file.
   *
   * @param value the flag
   * @return {@code true} or {@code null}
   */
  @Named("onlyTrue")
  default @Nullable Boolean onlyTrue(boolean value) {
    return value ? Boolean.TRUE : null;
  }
}
