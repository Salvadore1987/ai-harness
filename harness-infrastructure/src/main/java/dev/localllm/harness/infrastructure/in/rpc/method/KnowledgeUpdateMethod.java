package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.dto.result.KnowledgeCollectionResult;
import dev.localllm.harness.application.port.in.UpdateCollectionUseCase;
import dev.localllm.harness.infrastructure.in.rpc.RpcKnowledge;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeUpdateParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcKnowledgeMapper;

/**
 * {@code knowledge.update}: adds or removes sources of a collection or switches it.
 */
@Component
public class KnowledgeUpdateMethod implements RpcMethod {

  private final UpdateCollectionUseCase updateCollectionUseCase;
  private final RpcKnowledge knowledge;
  private final RpcKnowledgeMapper mapper;

  /**
   * Creates the method.
   *
   * @param updateCollectionUseCase changes the collection
   * @param knowledge directory, jobs and notifications
   * @param mapper converts params and results
   */
  public KnowledgeUpdateMethod(UpdateCollectionUseCase updateCollectionUseCase,
      RpcKnowledge knowledge,
      RpcKnowledgeMapper mapper) {
    this.updateCollectionUseCase = updateCollectionUseCase;
    this.knowledge = knowledge;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "knowledge.update";
  }

  @Override
  public Object invoke(RpcParams params) {
    KnowledgeUpdateParams request = params.read(KnowledgeUpdateParams.class);
    String collection = RpcParams.required(request.collection(), "collection");
    KnowledgeCollectionResult updated = updateCollectionUseCase.execute(
        mapper.toUpdateCommand(collection, knowledge.directory(request.cwd()), request));
    knowledge.changed(updated.name(), RpcKnowledge.SAVED);
    return mapper.toCollectionDto(updated);
  }
}
