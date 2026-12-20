package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.dto.result.KnowledgeCollectionResult;
import dev.localllm.harness.application.port.in.CreateCollectionUseCase;
import dev.localllm.harness.infrastructure.in.rpc.RpcKnowledge;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeCreateParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcKnowledgeMapper;

/**
 * {@code knowledge.create}: creates a collection; {@code knowledge.index} fills it.
 */
@Component
public class KnowledgeCreateMethod implements RpcMethod {

  private final CreateCollectionUseCase createCollectionUseCase;
  private final RpcKnowledge knowledge;
  private final RpcKnowledgeMapper mapper;

  /**
   * Creates the method.
   *
   * @param createCollectionUseCase creates the collection
   * @param knowledge directory, jobs and notifications
   * @param mapper converts params and results
   */
  public KnowledgeCreateMethod(CreateCollectionUseCase createCollectionUseCase,
      RpcKnowledge knowledge,
      RpcKnowledgeMapper mapper) {
    this.createCollectionUseCase = createCollectionUseCase;
    this.knowledge = knowledge;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "knowledge.create";
  }

  @Override
  public Object invoke(RpcParams params) {
    KnowledgeCreateParams request = params.read(KnowledgeCreateParams.class);
    String name = RpcParams.required(request.name(), "name");
    KnowledgeCollectionResult created = createCollectionUseCase.execute(
        mapper.toCreateCommand(name, knowledge.directory(request.cwd()), request));
    knowledge.changed(created.name(), RpcKnowledge.SAVED);
    return mapper.toCollectionDto(created);
  }
}
