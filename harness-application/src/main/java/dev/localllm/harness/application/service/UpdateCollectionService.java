package dev.localllm.harness.application.service;

import java.util.ArrayList;
import java.util.List;

import dev.localllm.harness.application.dto.command.UpdateCollectionCommand;
import dev.localllm.harness.application.dto.result.KnowledgeCollectionResult;
import dev.localllm.harness.application.mapper.KnowledgeApplicationMapper;
import dev.localllm.harness.application.model.KnowledgeCollection;
import dev.localllm.harness.application.model.KnowledgeSource;
import dev.localllm.harness.application.port.in.UpdateCollectionUseCase;
import dev.localllm.harness.application.port.out.DocumentSourcePort;
import dev.localllm.harness.application.port.out.KnowledgeCatalogPort;
import dev.localllm.harness.application.port.out.VectorIndexPort;

/**
 * Adds or removes sources of a collection, or switches it on or off.
 */
public class UpdateCollectionService implements UpdateCollectionUseCase {

  private final KnowledgeCatalog knowledgeCatalog;
  private final KnowledgeCatalogPort catalogPort;
  private final DocumentSourcePort documentSourcePort;
  private final VectorIndexPort vectorIndexPort;
  private final KnowledgeIndexer indexer;
  private final KnowledgeApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param knowledgeCatalog finds the collection
   * @param catalogPort stores the change
   * @param documentSourcePort tells a folder from a file
   * @param vectorIndexPort counts the indexed documents
   * @param indexer drops the documents of removed sources
   * @param mapper builds the result
   */
  public UpdateCollectionService(KnowledgeCatalog knowledgeCatalog,
      KnowledgeCatalogPort catalogPort, DocumentSourcePort documentSourcePort,
      VectorIndexPort vectorIndexPort, KnowledgeIndexer indexer,
      KnowledgeApplicationMapper mapper) {
    this.knowledgeCatalog = knowledgeCatalog;
    this.catalogPort = catalogPort;
    this.documentSourcePort = documentSourcePort;
    this.vectorIndexPort = vectorIndexPort;
    this.indexer = indexer;
    this.mapper = mapper;
  }

  @Override
  public KnowledgeCollectionResult execute(UpdateCollectionCommand command) {
    KnowledgeCollection collection =
        knowledgeCatalog.resolve(command.name(), command.workingDirectory());
    if (!command.addSources().isEmpty() || !command.removeSources().isEmpty()) {
      indexer.requireIdle(collection);
    }
    List<KnowledgeSource> removed = collection.sources().stream()
        .filter(source -> command.removeSources().contains(source.location()))
        .toList();
    List<KnowledgeSource> sources = new ArrayList<>(collection.sources());
    sources.removeAll(removed);
    command.addSources().stream()
        .map(path -> documentSourcePort.locate(
            command.workingDirectory().resolve(path).toAbsolutePath().normalize()))
        .filter(source -> !sources.contains(source))
        .forEach(sources::add);
    boolean enabled = command.enabled() == null ? collection.enabled() : command.enabled();
    KnowledgeCollection updated = new KnowledgeCollection(collection.id(), collection.name(),
        collection.scope(), collection.project(), sources, collection.embedding(),
        collection.chunking(), enabled);
    catalogPort.save(updated);
    indexer.forget(updated, removed);
    return mapper.toCollectionResult(updated, vectorIndexPort.documents(updated.id()).size(),
        vectorIndexPort.sizeBytes(updated.id()), indexer.isIndexing(updated.id()));
  }
}
