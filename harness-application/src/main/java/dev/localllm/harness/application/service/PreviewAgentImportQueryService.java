package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

import dev.localllm.harness.application.dto.query.PreviewAgentImportCriteria;
import dev.localllm.harness.application.dto.result.AgentImportResult;
import dev.localllm.harness.application.exception.UnreadableAgentFileException;
import dev.localllm.harness.application.mapper.AgentApplicationMapper;
import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.AgentDescriptor;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.StoredAgent;
import dev.localllm.harness.application.port.in.PreviewAgentImportQuery;
import dev.localllm.harness.application.port.out.AgentFilePort;
import dev.localllm.harness.application.port.out.ProviderCatalogPort;

/**
 * Reads an agent to import, also one written for Claude Code.
 */
public class PreviewAgentImportQueryService implements PreviewAgentImportQuery {

  /** Aliases and ids of the models Claude Code accepts in a subagent. */
  private static final Pattern CLAUDE_MODEL =
      Pattern.compile("(?:opus|sonnet|haiku|fable|opusplan|claude-.+?)(?:\\[1m])?");
  private static final String CLAUDE_CODE = "claude-code";

  private final AgentFilePort agentFilePort;
  private final AgentCatalog agentCatalog;
  private final AgentValidator validator;
  private final ProviderCatalogPort providerCatalogPort;
  private final AgentApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param agentFilePort reads the file
   * @param agentCatalog tells which names are taken
   * @param validator finds the mistakes
   * @param providerCatalogPort tells the provider of Claude Code
   * @param mapper builds the result
   */
  public PreviewAgentImportQueryService(
      AgentFilePort agentFilePort,
      AgentCatalog agentCatalog,
      AgentValidator validator,
      ProviderCatalogPort providerCatalogPort,
      AgentApplicationMapper mapper) {
    this.agentFilePort = agentFilePort;
    this.agentCatalog = agentCatalog;
    this.validator = validator;
    this.providerCatalogPort = providerCatalogPort;
    this.mapper = mapper;
  }

  @Override
  public AgentImportResult execute(PreviewAgentImportCriteria criteria) {
    Path workingDirectory = criteria.workingDirectory();
    AgentDefinition agent = complete(agentFilePort.definition(criteria.file()));
    if (agent.description().isBlank()) {
      throw new UnreadableAgentFileException("не хватает поля description");
    }
    List<StoredAgent> taken = agentCatalog.visible(workingDirectory).stream()
        .map(AgentDescriptor::agent)
        .filter(stored -> stored.name().equals(agent.name()))
        .toList();
    return mapper.toImportResult(agent, validator.validate(agent, workingDirectory), taken);
  }

  private AgentDefinition complete(AgentDefinition read) {
    AgentDefinition agent = HarnessModel.restore(read, mapper);
    String model = HarnessModel.INHERIT.equals(agent.model()) ? "" : agent.model();
    String provider = agent.provider().isBlank() && CLAUDE_MODEL.matcher(model).matches()
        ? claudeCode() : agent.provider();
    return mapper.withModel(agent, provider, model, agent.extra());
  }

  private String claudeCode() {
    return providerCatalogPort.listProviders().stream()
        .filter(info -> info.kind() == ProviderKind.CLAUDE_CODE)
        .map(info -> info.provider().value())
        .findFirst().orElse(CLAUDE_CODE);
  }
}
