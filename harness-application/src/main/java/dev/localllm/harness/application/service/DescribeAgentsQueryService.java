package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.time.Clock;
import java.util.List;

import dev.localllm.harness.application.dto.query.DescribeAgentsCriteria;
import dev.localllm.harness.application.dto.result.AgentsDocumentResult;
import dev.localllm.harness.application.mapper.AgentApplicationMapper;
import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.AgentDescriptor;
import dev.localllm.harness.application.model.AgentsDocument;
import dev.localllm.harness.application.model.StoredAgent;
import dev.localllm.harness.application.port.in.DescribeAgentsQuery;
import dev.localllm.harness.application.port.out.AgentsRendererPort;
import dev.localllm.harness.application.port.out.AnswerFilePort;
import dev.localllm.harness.application.port.out.ProjectDirectoryPort;

/**
 * Describes the agents a directory sees in one document. No agents make a document too.
 */
public class DescribeAgentsQueryService implements DescribeAgentsQuery {

  private static final String FILE_NAME = "harness-agents.md";

  private final AgentCatalog agentCatalog;
  private final AgentValidator validator;
  private final ProjectDirectoryPort projectDirectoryPort;
  private final AgentsRendererPort rendererPort;
  private final AnswerFilePort answerFilePort;
  private final Clock clock;
  private final AgentApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param agentCatalog agents of the directory
   * @param validator finds the mistakes
   * @param projectDirectoryPort tells the project of the directory
   * @param rendererPort formats the document
   * @param answerFilePort writes the file
   * @param clock time of the document
   * @param mapper builds the result
   */
  public DescribeAgentsQueryService(
      AgentCatalog agentCatalog,
      AgentValidator validator,
      ProjectDirectoryPort projectDirectoryPort,
      AgentsRendererPort rendererPort,
      AnswerFilePort answerFilePort,
      Clock clock,
      AgentApplicationMapper mapper) {
    this.agentCatalog = agentCatalog;
    this.validator = validator;
    this.projectDirectoryPort = projectDirectoryPort;
    this.rendererPort = rendererPort;
    this.answerFilePort = answerFilePort;
    this.clock = clock;
    this.mapper = mapper;
  }

  @Override
  public AgentsDocumentResult execute(DescribeAgentsCriteria criteria) {
    Path workingDirectory = criteria.workingDirectory();
    List<AgentsDocument.Entry> agents = agentCatalog.visible(workingDirectory).stream()
        .filter(agent -> !agent.overridden())
        .map(AgentDescriptor::agent)
        .map(agent -> entry(agent, workingDirectory))
        .toList();
    String markdown = rendererPort.render(new AgentsDocument(
        projectDirectoryPort.project(workingDirectory).orElse(null), clock.instant(), agents));
    return mapper.toDocumentResult(markdown, ExportFiles.write(answerFilePort,
        criteria.baseDirectory(), criteria.path(), FILE_NAME, criteria.overwrite(), markdown));
  }

  private AgentsDocument.Entry entry(StoredAgent agent, Path workingDirectory) {
    AgentDefinition definition = agent.definition();
    return new AgentsDocument.Entry(agent, definition == null
        ? List.of() : validator.validate(definition, workingDirectory));
  }
}
