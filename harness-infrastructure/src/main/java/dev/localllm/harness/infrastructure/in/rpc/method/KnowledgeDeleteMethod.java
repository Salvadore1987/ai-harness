package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.dto.result.KnowledgeCollectionResult;
import dev.localllm.harness.application.port.in.DeleteCollectionUseCase;
import dev.localllm.harness.infrastructure.in.rpc.RpcKnowledge;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeReferenceParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcKnowledgeMapper;

/**
 * {@code knowledge.delete}: deletes a collection with its index; the documents stay.
 */
@Component
public class KnowledgeDeleteMethod implements RpcMethod {

  private final DeleteCollectionUseCase deleteCollectionUseCase;
  private final RpcKnowledge knowledge;
  private final RpcKnowledgeMapper mapper;

  /**
   * Creates the method.
   *
   * @param deleteCollectionUseCase deletes the collection
   * @param knowledge directory, jobs and notifications
   * @param mapper converts params and results
   */
  public KnowledgeDeleteMethod(DeleteCollectionUseCase deleteCollectionUseCase,
      RpcKnowledge knowledge,
      RpcKnowledgeMapper mapper) {
    this.deleteCollectionUseCase = deleteCollectionUseCase;
    this.knowledge = knowledge;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "knowledge.delete";
  }

  @Override
  public Object invoke(RpcParams params) {
    KnowledgeReferenceParams request = params.read(KnowledgeReferenceParams.class);
    String collection = RpcParams.required(request.collection(), "collection");
    KnowledgeCollectionResult deleted = deleteCollectionUseCase.execute(
        mapper.toDeleteCommand(collection, knowledge.directory(request.cwd())));
    knowledge.changed(deleted.name(), RpcKnowledge.DELETED);
    return mapper.toCollectionDto(deleted);
  }
}
