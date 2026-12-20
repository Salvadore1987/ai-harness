package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.CancelIndexingUseCase;
import dev.localllm.harness.infrastructure.in.rpc.RpcKnowledge;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeCancelResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeReferenceParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcKnowledgeMapper;

/**
 * {@code knowledge.cancel}: stops the indexing of a collection after the current document.
 */
@Component
public class KnowledgeCancelMethod implements RpcMethod {

  private final CancelIndexingUseCase cancelIndexingUseCase;
  private final RpcKnowledge knowledge;
  private final RpcKnowledgeMapper mapper;

  /**
   * Creates the method.
   *
   * @param cancelIndexingUseCase stops the indexing
   * @param knowledge directory, jobs and notifications
   * @param mapper converts params and results
   */
  public KnowledgeCancelMethod(CancelIndexingUseCase cancelIndexingUseCase,
      RpcKnowledge knowledge,
      RpcKnowledgeMapper mapper) {
    this.cancelIndexingUseCase = cancelIndexingUseCase;
    this.knowledge = knowledge;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "knowledge.cancel";
  }

  @Override
  public Object invoke(RpcParams params) {
    KnowledgeReferenceParams request = params.read(KnowledgeReferenceParams.class);
    String collection = RpcParams.required(request.collection(), "collection");
    return new KnowledgeCancelResult(cancelIndexingUseCase.execute(
        mapper.toCancelCommand(collection, knowledge.directory(request.cwd()))));
  }
}
