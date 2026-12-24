package dev.localllm.harness.infrastructure.out.workflow.dto;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.MemoryScope;
import dev.localllm.harness.application.model.PermissionMode;
import dev.localllm.harness.application.model.WorkflowScope;

/**
 * Copy of an agent in the {@code run.json} of a workflow run.
 *
 * @param name agent name
 * @param scope where its file lives
 * @param file path of its file
 * @param revision revision of the file the copy was read from
 * @param definition the agent
 */
public record WorkflowRunFileAgent(
    String name,
    WorkflowScope scope,
    String file,
    String revision,
    Definition definition) {

  /**
   * The agent itself.
   *
   * @param name agent name
   * @param description when to use it
   * @param provider provider id
   * @param model model of the provider
   * @param thinking whether the model thinks before it answers
   * @param skills names of its skills
   * @param systemPrompt its role
   * @param permissionMode its permission mode, absent for the mode of the caller
   * @param memory scope of its memory, absent if it has none
   * @param extra fields the harness does not apply
   */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  public record Definition(
      String name,
      String description,
      String provider,
      String model,
      boolean thinking,
      List<String> skills,
      String systemPrompt,
      @Nullable PermissionMode permissionMode,
      @Nullable MemoryScope memory,
      Map<String, @Nullable Object> extra) {
  }
}
