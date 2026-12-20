package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.util.List;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.dto.command.CreateCollectionCommand;
import dev.localllm.harness.application.dto.result.KnowledgeCollectionResult;
import dev.localllm.harness.application.exception.KnowledgeRequiresProjectException;
import dev.localllm.harness.application.mapper.KnowledgeApplicationMapper;
import dev.localllm.harness.application.model.ChunkingPolicy;
import dev.localllm.harness.application.model.KnowledgeCollection;
import dev.localllm.harness.application.model.KnowledgeCollectionId;
import dev.localllm.harness.application.model.KnowledgeScope;
import dev.localllm.harness.application.model.KnowledgeSource;
import dev.localllm.harness.application.port.in.CreateCollectionUseCase;
import dev.localllm.harness.application.port.out.DocumentSourcePort;
import dev.localllm.harness.application.port.out.EmbeddingPort;
import dev.localllm.harness.application.port.out.KnowledgeCatalogPort;

/**
 * Creates a knowledge collection; its documents are embedded by the indexing.
 */
public class CreateCollectionService implements CreateCollectionUseCase {

  private final KnowledgeCatalog knowledgeCatalog;
  private final KnowledgeCatalogPort catalogPort;
  private final DocumentSourcePort documentSourcePort;
  private final EmbeddingPort embeddingPort;
  private final KnowledgeApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param knowledgeCatalog checks the name and finds the project
   * @param catalogPort stores the collection
   * @param documentSourcePort tells a folder from a file
   * @param embeddingPort the active embedding model the collection is fixed to
   * @param mapper builds the result
   */
  public CreateCollectionService(KnowledgeCatalog knowledgeCatalog,
      KnowledgeCatalogPort catalogPort, DocumentSourcePort documentSourcePort,
      EmbeddingPort embeddingPort, KnowledgeApplicationMapper mapper) {
    this.knowledgeCatalog = knowledgeCatalog;
    this.catalogPort = catalogPort;
    this.documentSourcePort = documentSourcePort;
    this.embeddingPort = embeddingPort;
    this.mapper = mapper;
  }

  @Override
  public KnowledgeCollectionResult execute(CreateCollectionCommand command) {
    @Nullable Path project = null;
    if (command.scope() == KnowledgeScope.PROJECT) {
      project = knowledgeCatalog.project(command.workingDirectory())
          .orElseThrow(() -> new KnowledgeRequiresProjectException(
              command.workingDirectory().toString()));
    }
    String name = knowledgeCatalog.name(command.name(), command.scope(), project);
    List<KnowledgeSource> sources = command.sources().stream()
        .map(path -> documentSourcePort.locate(
            command.workingDirectory().resolve(path).toAbsolutePath().normalize()))
        .distinct()
        .toList();
    KnowledgeCollection collection = new KnowledgeCollection(KnowledgeCollectionId.newId(), name,
        command.scope(), project, sources, embeddingPort.profile(), ChunkingPolicy.DEFAULT, true);
    catalogPort.save(collection);
    return mapper.toCollectionResult(collection, 0, 0, false);
  }
}
