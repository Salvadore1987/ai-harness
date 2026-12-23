package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.exception.AgentNotFoundException;
import dev.localllm.harness.application.exception.AgentRequiresProjectException;
import dev.localllm.harness.application.model.AgentDescriptor;
import dev.localllm.harness.application.model.AgentName;
import dev.localllm.harness.application.model.StoredAgent;
import dev.localllm.harness.application.model.WorkflowScope;
import dev.localllm.harness.application.port.out.AgentCatalogPort;
import dev.localllm.harness.application.port.out.ProjectDirectoryPort;

/**
 * Agents a session sees: the global ones, and in a project also those of the project. The files
 * are read on every call, so that a change of an agent works at once.
 */
public class AgentCatalog {

  private final AgentCatalogPort catalogPort;
  private final ProjectDirectoryPort projectDirectoryPort;

  /**
   * Creates the catalog.
   *
   * @param catalogPort agent files
   * @param projectDirectoryPort tells the project of a working directory
   */
  public AgentCatalog(AgentCatalogPort catalogPort, ProjectDirectoryPort projectDirectoryPort) {
    this.catalogPort = catalogPort;
    this.projectDirectoryPort = projectDirectoryPort;
  }

  /**
   * Lists the agents of a session. A project agent overrides the global one of the same name,
   * also when its file cannot be read.
   *
   * @param workingDirectory directory of the session; {@code null} for the global agents
   * @return agents sorted by name, the project one before the global one it overrides
   */
  public List<AgentDescriptor> visible(@Nullable Path workingDirectory) {
    List<StoredAgent> agents = catalogPort.list(project(workingDirectory));
    Set<String> local = agents.stream()
        .filter(agent -> agent.scope() == WorkflowScope.PROJECT)
        .map(StoredAgent::name)
        .collect(Collectors.toSet());
    return agents.stream()
        .map(agent -> new AgentDescriptor(agent,
            agent.scope() == WorkflowScope.GLOBAL && local.contains(agent.name())))
        .toList();
  }

  /**
   * Finds the agent a name means in a session: the project one, then the global one.
   *
   * @param name agent name
   * @param workingDirectory directory of the session; {@code null} for the global agents
   * @return the agent, maybe one whose file cannot be read
   * @throws AgentNotFoundException if the session sees no agent with this name
   */
  public StoredAgent resolve(AgentName name, @Nullable Path workingDirectory) {
    return find(name, workingDirectory)
        .orElseThrow(() -> new AgentNotFoundException(name.value()));
  }

  /**
   * Finds the agent a name means in a session, if there is one.
   *
   * @param name agent name
   * @param workingDirectory directory of the session; {@code null} for the global agents
   * @return the agent, maybe one whose file cannot be read; empty if the session sees none
   */
  public Optional<StoredAgent> find(AgentName name, @Nullable Path workingDirectory) {
    Path project = project(workingDirectory);
    Optional<StoredAgent> local =
        project == null ? Optional.empty() : catalogPort.find(name, project);
    return local.or(() -> catalogPort.find(name, null));
  }

  /**
   * Finds the project whose files a scope means.
   *
   * @param scope the scope
   * @param workingDirectory directory of the session
   * @return project directory, {@code null} for the global scope
   * @throws AgentRequiresProjectException for the project scope in a chat
   */
  public @Nullable Path project(WorkflowScope scope, Path workingDirectory) {
    return scope == WorkflowScope.GLOBAL ? null
        : projectDirectoryPort.project(workingDirectory).orElseThrow(
            () -> new AgentRequiresProjectException(workingDirectory.toString()));
  }

  private @Nullable Path project(@Nullable Path workingDirectory) {
    return workingDirectory == null
        ? null : projectDirectoryPort.project(workingDirectory).orElse(null);
  }
}
