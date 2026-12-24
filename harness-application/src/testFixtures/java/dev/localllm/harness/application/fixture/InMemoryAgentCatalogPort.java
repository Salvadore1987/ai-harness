package dev.localllm.harness.application.fixture;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.dto.command.CreateAgentCommand;
import dev.localllm.harness.application.exception.AgentConflictException;
import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.AgentFile;
import dev.localllm.harness.application.model.AgentName;
import dev.localllm.harness.application.model.StoredAgent;
import dev.localllm.harness.application.model.WorkflowScope;
import dev.localllm.harness.application.port.in.CreateAgentUseCase;
import dev.localllm.harness.application.port.out.AgentCatalogPort;
import dev.localllm.harness.application.service.AgentCatalog;
import dev.localllm.harness.application.service.AgentValidator;
import dev.localllm.harness.application.service.CreateAgentService;
import dev.localllm.harness.application.service.SubAgentTool;

/**
 * Agents kept in memory; a revision is a counter.
 */
public final class InMemoryAgentCatalogPort implements AgentCatalogPort {

  private final Map<String, StoredAgent> agents = new TreeMap<>();
  private int revisions;

  /**
   * The tool {@code agent_run} over these agents, with the provider {@code ollama} and no skills.
   *
   * @return the tool
   */
  public SubAgentTool tool() {
    return new SubAgentTool(new AgentCatalog(this, new FakeProjectDirectoryPort()),
        new AgentValidator(new FakeProviderCatalogPort(
            FakeProviderCatalogPort.OLLAMA, FakeProviderCatalogPort.CLAUDE_CODE),
            new InMemorySkillCatalogPort().catalog()));
  }

  /**
   * Creates project agents from calls whose arguments text is {@code name provider}.
   *
   * @return the use case
   */
  public CreateAgentUseCase creator() {
    FakeProviderCatalogPort providers = new FakeProviderCatalogPort(
        FakeProviderCatalogPort.OLLAMA, FakeProviderCatalogPort.CLAUDE_CODE);
    return new CreateAgentService((call, directory) -> {
      String[] parts = call.argumentsJson().split(" ", -1);
      return parts.length != 2 ? Optional.empty()
          : Optional.of(new CreateAgentCommand(new AgentDefinition(parts[0], "When to use",
              parts[1], "qwen3.5:27b", false, List.of(), "Role", null, null, Map.of()),
              WorkflowScope.PROJECT, directory));
    }, new AgentCatalog(this, new FakeProjectDirectoryPort()), this,
        new AgentValidator(providers, new InMemorySkillCatalogPort().catalog()), providers);
  }

  /**
   * Adds a global agent file that cannot be read.
   *
   * @param name its name
   * @param error the reason
   */
  public void addBroken(String name, String error) {
    agents.put(key(name, null),
        new StoredAgent(name, WorkflowScope.GLOBAL, file(name, null), null, error, "broken"));
  }

  @Override
  public List<StoredAgent> list(@Nullable Path project) {
    List<StoredAgent> visible = new ArrayList<>();
    agents.forEach((key, agent) -> {
      if (key.equals(key(agent.name(), null)) || key.equals(key(agent.name(), project))) {
        visible.add(agent);
      }
    });
    visible.sort(Comparator.comparing(StoredAgent::name)
        .thenComparing(StoredAgent::scope, Comparator.reverseOrder()));
    return List.copyOf(visible);
  }

  @Override
  public Optional<StoredAgent> find(AgentName name, @Nullable Path project) {
    return Optional.ofNullable(agents.get(key(name.value(), project)));
  }

  @Override
  public AgentFile preview(AgentDefinition definition, @Nullable Path project) {
    return new AgentFile(file(definition.name(), project), definition.toString());
  }

  @Override
  public String save(AgentDefinition definition, @Nullable Path project,
      @Nullable String revision) {
    AgentName name = new AgentName(definition.name());
    String current = find(name, project).map(StoredAgent::revision).orElse(null);
    if (!Objects.equals(current, revision)) {
      throw new AgentConflictException(name.value());
    }
    String next = "r" + ++revisions;
    agents.put(key(name.value(), project), new StoredAgent(name.value(),
        project == null ? WorkflowScope.GLOBAL : WorkflowScope.PROJECT,
        file(name.value(), project), definition, null, next));
    return next;
  }

  @Override
  public boolean delete(AgentName name, @Nullable Path project) {
    return agents.remove(key(name.value(), project)) != null;
  }

  /**
   * Path an agent of this port has.
   *
   * @param name agent name
   * @param project project directory, {@code null} for a global agent
   * @return path of its file
   */
  public static Path file(String name, @Nullable Path project) {
    return (project == null ? Path.of("/harness") : project.resolve(".harness"))
        .resolve("agents").resolve(name + ".md");
  }

  private static String key(String name, @Nullable Path project) {
    return project + "/" + name;
  }
}
