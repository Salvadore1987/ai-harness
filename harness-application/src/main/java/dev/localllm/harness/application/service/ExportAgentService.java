package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.util.Objects;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.dto.command.ExportAgentCommand;
import dev.localllm.harness.application.dto.result.ExportedAgentResult;
import dev.localllm.harness.application.exception.AgentNotFoundException;
import dev.localllm.harness.application.exception.UnreadableAgentFileException;
import dev.localllm.harness.application.mapper.AgentApplicationMapper;
import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.AgentName;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.StoredAgent;
import dev.localllm.harness.application.port.in.ExportAgentUseCase;
import dev.localllm.harness.application.port.out.AgentCatalogPort;
import dev.localllm.harness.application.port.out.AgentFilePort;
import dev.localllm.harness.application.port.out.AnswerFilePort;
import dev.localllm.harness.application.port.out.ProviderCatalogPort;

/**
 * Exports an agent to a file of its own. Without a change of the model the file is copied as it
 * is, also one that cannot be read as an agent.
 */
public class ExportAgentService implements ExportAgentUseCase {

  private final AgentCatalog agentCatalog;
  private final AgentCatalogPort catalogPort;
  private final AgentFilePort agentFilePort;
  private final ProviderCatalogPort providerCatalogPort;
  private final AnswerFilePort answerFilePort;
  private final AgentApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param agentCatalog tells where the files live
   * @param catalogPort agent files
   * @param agentFilePort reads the text of a file
   * @param providerCatalogPort tells whose models Claude Code knows
   * @param answerFilePort writes the file
   * @param mapper builds the result
   */
  public ExportAgentService(
      AgentCatalog agentCatalog,
      AgentCatalogPort catalogPort,
      AgentFilePort agentFilePort,
      ProviderCatalogPort providerCatalogPort,
      AnswerFilePort answerFilePort,
      AgentApplicationMapper mapper) {
    this.agentCatalog = agentCatalog;
    this.catalogPort = catalogPort;
    this.agentFilePort = agentFilePort;
    this.providerCatalogPort = providerCatalogPort;
    this.answerFilePort = answerFilePort;
    this.mapper = mapper;
  }

  @Override
  public ExportedAgentResult execute(ExportAgentCommand command) {
    StoredAgent agent = find(command);
    String markdown = command.modelInherit() ? inherited(agent) : agentFilePort.text(agent.file());
    Path file = ExportFiles.write(answerFilePort, command.baseDirectory(), command.path(),
        agent.name() + ".md", command.overwrite(), markdown);
    return mapper.toExportedResult(markdown, file,
        !command.modelInherit() && foreign(agent.definition()));
  }

  private StoredAgent find(ExportAgentCommand command) {
    AgentName name = new AgentName(command.name());
    return command.scope() == null
        ? agentCatalog.resolve(name, command.workingDirectory())
        : catalogPort.find(name,
                agentCatalog.project(command.scope(), command.workingDirectory()))
            .orElseThrow(() -> new AgentNotFoundException(command.name()));
  }

  private String inherited(StoredAgent agent) {
    AgentDefinition definition = agent.definition();
    if (definition == null) {
      throw new UnreadableAgentFileException(Objects.toString(agent.error(), ""));
    }
    return catalogPort.preview(HarnessModel.hide(definition, mapper), null).text();
  }

  private boolean foreign(@Nullable AgentDefinition agent) {
    return agent != null && !agent.provider().isBlank()
        && providerCatalogPort.listProviders().stream()
            .noneMatch(info -> info.provider().value().equals(agent.provider())
                && (info.kind() == ProviderKind.CLAUDE_CODE
                    || info.kind() == ProviderKind.ANTHROPIC));
  }
}
