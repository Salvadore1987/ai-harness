package dev.localllm.harness.application.fixture;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.exception.WorkflowConflictException;
import dev.localllm.harness.application.model.StoredWorkflow;
import dev.localllm.harness.application.model.WorkflowDefinition;
import dev.localllm.harness.application.model.WorkflowName;
import dev.localllm.harness.application.model.WorkflowScope;
import dev.localllm.harness.application.port.out.WorkflowCatalogPort;

/**
 * Workflows kept in memory; a revision is a counter.
 */
public final class InMemoryWorkflowCatalogPort implements WorkflowCatalogPort {

  private final Map<String, StoredWorkflow> workflows = new TreeMap<>();
  private int revisions;

  /**
   * Adds a global workflow file that cannot be read.
   *
   * @param name its name
   * @param error the reason
   */
  public void addBroken(String name, String error) {
    workflows.put(key(name, null),
        new StoredWorkflow(name, WorkflowScope.GLOBAL, null, error, "broken", false));
  }

  @Override
  public List<StoredWorkflow> list(@Nullable Path project) {
    Map<String, StoredWorkflow> byName = new TreeMap<>();
    workflows.values().stream().filter(workflow -> workflow.scope() == WorkflowScope.GLOBAL)
        .forEach(workflow -> byName.put(workflow.name(), workflow));
    if (project != null) {
      workflows.forEach((key, workflow) -> {
        if (key.equals(key(workflow.name(), project))) {
          byName.put(workflow.name(), workflow);
        }
      });
    }
    return List.copyOf(byName.values());
  }

  @Override
  public Optional<StoredWorkflow> find(WorkflowName name, @Nullable Path project) {
    return Optional.ofNullable(workflows.get(key(name.value(), project)));
  }

  @Override
  public String save(WorkflowName name, WorkflowDefinition definition, @Nullable Path project,
      @Nullable String revision) {
    String current = find(name, project).map(StoredWorkflow::revision).orElse(null);
    if (!Objects.equals(current, revision)) {
      throw new WorkflowConflictException(name.value());
    }
    String next = "r" + ++revisions;
    workflows.put(key(name.value(), project), new StoredWorkflow(name.value(),
        project == null ? WorkflowScope.GLOBAL : WorkflowScope.PROJECT, definition, null, next,
        false));
    return next;
  }

  @Override
  public boolean delete(WorkflowName name, @Nullable Path project) {
    return workflows.remove(key(name.value(), project)) != null;
  }

  private static String key(String name, @Nullable Path project) {
    return project + "/" + name;
  }
}
