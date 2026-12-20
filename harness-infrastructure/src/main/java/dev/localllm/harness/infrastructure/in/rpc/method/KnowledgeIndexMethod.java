package dev.localllm.harness.infrastructure.in.rpc.method;

import java.nio.file.Path;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.dto.result.IndexingResult;
import dev.localllm.harness.application.port.in.IndexCollectionUseCase;
import dev.localllm.harness.infrastructure.in.rpc.RpcKnowledge;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeReferenceParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcKnowledgeMapper;

/**
 * {@code knowledge.index}: indexes the new and changed documents of a collection; answers when
 * it is done, with {@code knowledge.progress} notifications meanwhile.
 */
@Component
public class KnowledgeIndexMethod implements RpcMethod {

  private final IndexCollectionUseCase indexCollectionUseCase;
  private final RpcKnowledge knowledge;
  private final RpcKnowledgeMapper mapper;

  /**
   * Creates the method.
   *
   * @param indexCollectionUseCase indexes the collection
   * @param knowledge directory, jobs and notifications
   * @param mapper converts params and results
   */
  public KnowledgeIndexMethod(IndexCollectionUseCase indexCollectionUseCase,
      RpcKnowledge knowledge,
      RpcKnowledgeMapper mapper) {
    this.indexCollectionUseCase = indexCollectionUseCase;
    this.knowledge = knowledge;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "knowledge.index";
  }

  @Override
  public Object invoke(RpcParams params) {
    KnowledgeReferenceParams request = params.read(KnowledgeReferenceParams.class);
    String collection = RpcParams.required(request.collection(), "collection");
    Path cwd = knowledge.directory(request.cwd());
    IndexingResult result = knowledge.run(
        () -> indexCollectionUseCase.execute(mapper.toIndexCommand(collection, cwd)));
    knowledge.changed(result.collection(), RpcKnowledge.INDEXED);
    return mapper.toIndexResult(result);
  }
}
