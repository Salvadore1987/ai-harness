package dev.localllm.harness.application.service;

import java.util.ArrayList;
import java.util.List;

import dev.localllm.harness.application.dto.command.AddSessionToKnowledgeCommand;
import dev.localllm.harness.application.dto.result.IndexingResult;
import dev.localllm.harness.application.exception.SessionNotFoundException;
import dev.localllm.harness.application.model.ChunkingPolicy;
import dev.localllm.harness.application.model.KnowledgeCollection;
import dev.localllm.harness.application.model.KnowledgeCollectionId;
import dev.localllm.harness.application.model.KnowledgeScope;
import dev.localllm.harness.application.model.KnowledgeSource;
import dev.localllm.harness.application.port.in.AddSessionToKnowledgeUseCase;
import dev.localllm.harness.application.port.out.EmbeddingPort;
import dev.localllm.harness.application.port.out.KnowledgeCatalogPort;
import dev.localllm.harness.application.port.out.SessionTranscriptPort;

/**
 * Adds a session to the global collection of saved conversations, creating it on first use, and
 * indexes the collection; sessions already in it are unchanged and are not embedded again.
 */
public class AddSessionToKnowledgeService implements AddSessionToKnowledgeUseCase {

  /** Name of the global collection of saved conversations. */
  public static final String CONVERSATIONS = "conversations";

  private final KnowledgeCatalogPort catalogPort;
  private final SessionTranscriptPort transcriptPort;
  private final EmbeddingPort embeddingPort;
  private final KnowledgeIndexer indexer;

  /**
   * Creates the service.
   *
   * @param catalogPort finds or stores the collection
   * @param transcriptPort tells whether the session has messages
   * @param embeddingPort the active embedding model of a new collection
   * @param indexer indexes the collection
   */
  public AddSessionToKnowledgeService(KnowledgeCatalogPort catalogPort,
      SessionTranscriptPort transcriptPort, EmbeddingPort embeddingPort,
      KnowledgeIndexer indexer) {
    this.catalogPort = catalogPort;
    this.transcriptPort = transcriptPort;
    this.embeddingPort = embeddingPort;
    this.indexer = indexer;
  }

  @Override
  public IndexingResult execute(AddSessionToKnowledgeCommand command) {
    if (transcriptPort.read(command.sessionId()).isEmpty()) {
      throw new SessionNotFoundException(command.sessionId().toString());
    }
    KnowledgeCollection collection = catalogPort.findAll().stream()
        .filter(candidate -> candidate.scope() == KnowledgeScope.GLOBAL
            && candidate.name().equals(CONVERSATIONS))
        .findFirst()
        .orElseGet(() -> new KnowledgeCollection(KnowledgeCollectionId.newId(), CONVERSATIONS,
            KnowledgeScope.GLOBAL, null, List.of(), embeddingPort.profile(),
            ChunkingPolicy.DEFAULT, true));
    KnowledgeSource source = KnowledgeSource.session(command.sessionId());
    if (!collection.sources().contains(source)) {
      List<KnowledgeSource> sources = new ArrayList<>(collection.sources());
      sources.add(source);
      collection = new KnowledgeCollection(collection.id(), collection.name(),
          collection.scope(), collection.project(), sources, collection.embedding(),
          collection.chunking(), collection.enabled());
      catalogPort.save(collection);
    }
    return indexer.index(collection);
  }
}
