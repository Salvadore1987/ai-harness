package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.util.List;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.dto.command.ImportCollectionCommand;
import dev.localllm.harness.application.dto.result.ImportedCollectionResult;
import dev.localllm.harness.application.exception.KnowledgeRequiresProjectException;
import dev.localllm.harness.application.mapper.KnowledgeApplicationMapper;
import dev.localllm.harness.application.model.EmbeddingProfile;
import dev.localllm.harness.application.model.IndexedChunk;
import dev.localllm.harness.application.model.KnowledgeBundle;
import dev.localllm.harness.application.model.KnowledgeCollection;
import dev.localllm.harness.application.model.KnowledgeCollectionId;
import dev.localllm.harness.application.model.KnowledgeScope;
import dev.localllm.harness.application.model.KnowledgeSource;
import dev.localllm.harness.application.model.KnowledgeSourceKind;
import dev.localllm.harness.application.port.in.ImportCollectionUseCase;
import dev.localllm.harness.application.port.out.EmbeddingPort;
import dev.localllm.harness.application.port.out.KnowledgeBundlePort;
import dev.localllm.harness.application.port.out.KnowledgeCatalogPort;
import dev.localllm.harness.application.port.out.VectorIndexPort;

/**
 * Creates a collection from a bundle. Vectors of the active embedding model are taken as they
 * are, others are made anew from the text. The collection appears once it is complete.
 */
public class ImportCollectionService implements ImportCollectionUseCase {

  private final KnowledgeCatalog knowledgeCatalog;
  private final KnowledgeCatalogPort catalogPort;
  private final VectorIndexPort vectorIndexPort;
  private final EmbeddingPort embeddingPort;
  private final KnowledgeBundlePort bundlePort;
  private final KnowledgeIndexer indexer;
  private final KnowledgeApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param knowledgeCatalog finds the project and a free name
   * @param catalogPort stores the collection
   * @param vectorIndexPort drops an index that could not be completed
   * @param embeddingPort the active embedding model
   * @param bundlePort reads the file
   * @param indexer embeds and stores the chunks
   * @param mapper builds the result
   */
  public ImportCollectionService(KnowledgeCatalog knowledgeCatalog,
      KnowledgeCatalogPort catalogPort, VectorIndexPort vectorIndexPort,
      EmbeddingPort embeddingPort, KnowledgeBundlePort bundlePort, KnowledgeIndexer indexer,
      KnowledgeApplicationMapper mapper) {
    this.knowledgeCatalog = knowledgeCatalog;
    this.catalogPort = catalogPort;
    this.vectorIndexPort = vectorIndexPort;
    this.embeddingPort = embeddingPort;
    this.bundlePort = bundlePort;
    this.indexer = indexer;
    this.mapper = mapper;
  }

  @Override
  public ImportedCollectionResult execute(ImportCollectionCommand command) {
    KnowledgeBundle bundle = bundlePort.read(command.workingDirectory()
        .resolve(command.path().strip()).toAbsolutePath().normalize());
    @Nullable Path project = null;
    if (bundle.scope() == KnowledgeScope.PROJECT) {
      project = knowledgeCatalog.project(command.workingDirectory())
          .orElseThrow(() -> new KnowledgeRequiresProjectException(
              command.workingDirectory().toString()));
    }
    String name = knowledgeCatalog.freeName(bundle.name(), bundle.scope(), project);
    EmbeddingProfile active = embeddingPort.profile();
    List<KnowledgeSource> sources = bundle.sources().stream()
        .map(source -> new KnowledgeSource(KnowledgeSourceKind.IMPORTED, source.location()))
        .toList();
    KnowledgeCollection collection = new KnowledgeCollection(KnowledgeCollectionId.newId(), name,
        bundle.scope(), project, sources, active, bundle.chunking(), true);
    boolean reembedded = !bundle.hasVectors() || !active.equals(bundle.embedding());
    List<IndexedChunk> chunks = reembedded
        ? indexer.embed(collection, bundle.chunks()) : bundle.chunks();
    try {
      indexer.store(collection.id(), chunks);
      catalogPort.save(collection);
    } catch (RuntimeException e) {
      vectorIndexPort.drop(collection.id());
      throw e;
    }
    return mapper.toImportedCollectionResult(name,
        vectorIndexPort.documents(collection.id()).size(), chunks.size(), reembedded);
  }
}
