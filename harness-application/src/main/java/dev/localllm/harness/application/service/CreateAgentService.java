package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.dto.command.CreateAgentCommand;
import dev.localllm.harness.application.dto.query.NewAgentCriteria;
import dev.localllm.harness.application.exception.AgentAlreadyExistsException;
import dev.localllm.harness.application.exception.InvalidAgentDefinitionException;
import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.AgentFile;
import dev.localllm.harness.application.model.AgentName;
import dev.localllm.harness.application.model.AgentProblem;
import dev.localllm.harness.application.port.in.CreateAgentUseCase;
import dev.localllm.harness.application.port.out.AgentCatalogPort;
import dev.localllm.harness.application.port.out.AgentDraftPort;
import dev.localllm.harness.application.port.out.ProviderCatalogPort;

/**
 * Creates an agent the model described. Only an agent without mistakes is written.
 */
public class CreateAgentService implements CreateAgentUseCase {

  private static final String UNREADABLE = "definition must be an object with the texts name, "
      + "description, provider, model and systemPrompt; optional are thinking (true or false), "
      + "skills (a list of names), permissionMode and memory. scope is project or global.";

  private final AgentDraftPort draftPort;
  private final AgentCatalog agentCatalog;
  private final AgentCatalogPort catalogPort;
  private final AgentValidator validator;
  private final ProviderCatalogPort providerCatalogPort;

  /**
   * Creates the service.
   *
   * @param draftPort reads the agent from the call
   * @param agentCatalog tells where the files live
   * @param catalogPort agent files
   * @param validator finds the mistakes
   * @param providerCatalogPort providers named to a model that chose a wrong one
   */
  public CreateAgentService(
      AgentDraftPort draftPort,
      AgentCatalog agentCatalog,
      AgentCatalogPort catalogPort,
      AgentValidator validator,
      ProviderCatalogPort providerCatalogPort) {
    this.draftPort = draftPort;
    this.agentCatalog = agentCatalog;
    this.catalogPort = catalogPort;
    this.validator = validator;
    this.providerCatalogPort = providerCatalogPort;
  }

  @Override
  public AgentFile preview(NewAgentCriteria criteria) {
    CreateAgentCommand command = draftPort.read(criteria.call(), criteria.workingDirectory())
        .orElseThrow(() -> new InvalidAgentDefinitionException(UNREADABLE));
    return check(command, project(command));
  }

  @Override
  public AgentFile execute(CreateAgentCommand command) {
    Path project = project(command);
    AgentFile file = check(command, project);
    // Without a revision the port refuses to replace a file that has appeared since the check.
    catalogPort.save(command.definition(), project, null);
    return file;
  }

  private @Nullable Path project(CreateAgentCommand command) {
    return agentCatalog.project(command.scope(), command.workingDirectory());
  }

  private AgentFile check(CreateAgentCommand command, @Nullable Path project) {
    AgentDefinition agent = command.definition();
    List<AgentProblem> problems = validator.validate(agent, command.workingDirectory()).stream()
        .filter(AgentProblem::blocking).toList();
    if (!problems.isEmpty()) {
      throw new InvalidAgentDefinitionException(describe(problems));
    }
    if (catalogPort.find(new AgentName(agent.name()), project).isPresent()) {
      throw new AgentAlreadyExistsException(agent.name());
    }
    return catalogPort.preview(agent, project);
  }

  /** The model does not know the providers, so they are always named. */
  private String describe(List<AgentProblem> problems) {
    return problems.stream()
        .map(problem -> problem.kind().name().toLowerCase(Locale.ROOT) + " " + problem.detail())
        .collect(Collectors.joining("; "))
        + ". A name has lower-case Latin letters, digits and hyphens. Providers with their "
        + "default models: "
        + providerCatalogPort.listProviders().stream()
            .map(info -> info.provider() + " (" + info.defaultModel() + ")")
            .collect(Collectors.joining(", "));
  }
}
