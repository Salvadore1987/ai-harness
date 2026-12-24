package dev.localllm.harness.application.port.out;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.AgentFile;
import dev.localllm.harness.application.model.AgentName;
import dev.localllm.harness.application.model.StoredAgent;

/**
 * Agent files: the global ones and those of a project.
 */
public interface AgentCatalogPort {

  /**
   * Lists the agents of both scopes. A global agent is listed also when the project has one of
   * the same name.
   *
   * @param project project directory, {@code null} for the global agents only
   * @return agents sorted by name, the project one before the global one, unreadable files
   *     included
   */
  List<StoredAgent> list(@Nullable Path project);

  /**
   * Reads an agent of one scope.
   *
   * @param name its name
   * @param project project directory, {@code null} for a global agent
   * @return the agent, empty if there is no such file
   */
  Optional<StoredAgent> find(AgentName name, @Nullable Path project);

  /**
   * Builds the file that {@link #save} would write.
   *
   * @param definition the agent
   * @param project project directory, {@code null} for a global agent
   * @return path and text of the file, not written
   * @throws dev.localllm.harness.application.exception.InvalidAgentNameException if its name
   *     cannot be a file name
   */
  AgentFile preview(AgentDefinition definition, @Nullable Path project);

  /**
   * Writes an agent to the file of its name.
   *
   * @param definition the agent
   * @param project project directory, {@code null} for a global agent
   * @param revision revision the change is based on, {@code null} for a new file
   * @return the new revision
   * @throws dev.localllm.harness.application.exception.InvalidAgentNameException if its name
   *     cannot be a file name
   * @throws dev.localllm.harness.application.exception.AgentConflictException if the file has
   *     another revision
   */
  String save(AgentDefinition definition, @Nullable Path project, @Nullable String revision);

  /**
   * Deletes an agent file.
   *
   * @param name its name
   * @param project project directory, {@code null} for a global agent
   * @return whether there was one
   */
  boolean delete(AgentName name, @Nullable Path project);
}
