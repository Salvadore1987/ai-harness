package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.AgentName;
import dev.localllm.harness.application.model.AgentProblem;
import dev.localllm.harness.application.model.AgentProblem.Kind;
import dev.localllm.harness.application.model.SkillDescriptor;
import dev.localllm.harness.application.port.out.ProviderCatalogPort;

/**
 * Checks an agent: its name, required fields, provider, skills and values. Whether the provider
 * is available and offers the model is checked when the agent starts.
 */
public class AgentValidator {

  private final ProviderCatalogPort providerCatalogPort;
  private final SkillCatalog skillCatalog;

  /**
   * Creates the validator.
   *
   * @param providerCatalogPort configured providers
   * @param skillCatalog skills a session sees
   */
  public AgentValidator(ProviderCatalogPort providerCatalogPort, SkillCatalog skillCatalog) {
    this.providerCatalogPort = providerCatalogPort;
    this.skillCatalog = skillCatalog;
  }

  /**
   * Finds the mistakes in an agent.
   *
   * @param agent the agent, stored or not
   * @param workingDirectory directory of the session, tells the visible skills; {@code null} for
   *     the global skills
   * @return broken rules and warnings; the agent can be used if none is blocking
   */
  public List<AgentProblem> validate(AgentDefinition agent, @Nullable Path workingDirectory) {
    List<AgentProblem> problems = new ArrayList<>();
    if (!AgentName.isValid(agent.name())) {
      problems.add(new AgentProblem(Kind.INVALID_NAME, agent.name()));
    }
    checkRequired("description", agent.description(), problems);
    checkRequired("provider", agent.provider(), problems);
    checkRequired("model", agent.model(), problems);
    if (!agent.provider().isBlank() && providerCatalogPort.listProviders().stream()
        .noneMatch(info -> info.provider().value().equals(agent.provider()))) {
      problems.add(new AgentProblem(Kind.UNKNOWN_PROVIDER, agent.provider()));
    }
    checkSkills(agent.skills(), workingDirectory, problems);
    checkValue("permissionMode", agent.permissionMode(), agent, problems);
    checkValue("memory", agent.memory(), agent, problems);
    if (agent.extra().containsKey("tools")) {
      problems.add(new AgentProblem(Kind.IGNORED_FIELD, "tools"));
    }
    return List.copyOf(problems);
  }

  private static void checkRequired(String field, String value, List<AgentProblem> problems) {
    if (value.isBlank()) {
      problems.add(new AgentProblem(Kind.FIELD_REQUIRED, field));
    }
  }

  private void checkSkills(List<String> skills, @Nullable Path workingDirectory,
      List<AgentProblem> problems) {
    if (skills.isEmpty()) {
      return;
    }
    Set<String> visible = skillCatalog.visible(workingDirectory).stream()
        .map(SkillDescriptor::name).collect(Collectors.toSet());
    skills.stream().distinct().filter(skill -> !visible.contains(skill))
        .forEach(skill -> problems.add(new AgentProblem(Kind.UNKNOWN_SKILL, skill)));
  }

  /** A value the harness does not know stays among the extra fields. */
  private static void checkValue(String field, @Nullable Object known, AgentDefinition agent,
      List<AgentProblem> problems) {
    if (known == null && agent.extra().get(field) != null) {
      problems.add(new AgentProblem(Kind.INVALID_VALUE, field));
    }
  }
}
