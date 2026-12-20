package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.ExportCollectionUseCase;
import dev.localllm.harness.infrastructure.in.rpc.RpcKnowledge;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeExportParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcKnowledgeMapper;

/**
 * {@code knowledge.export}: exports a collection with the text of its documents to a file.
 */
@Component
public class KnowledgeExportMethod implements RpcMethod {

  private final ExportCollectionUseCase exportCollectionUseCase;
  private final RpcKnowledge knowledge;
  private final RpcKnowledgeMapper mapper;

  /**
   * Creates the method.
   *
   * @param exportCollectionUseCase writes the file
   * @param knowledge directory, jobs and notifications
   * @param mapper converts params and results
   */
  public KnowledgeExportMethod(ExportCollectionUseCase exportCollectionUseCase,
      RpcKnowledge knowledge,
      RpcKnowledgeMapper mapper) {
    this.exportCollectionUseCase = exportCollectionUseCase;
    this.knowledge = knowledge;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "knowledge.export";
  }

  @Override
  public Object invoke(RpcParams params) {
    KnowledgeExportParams request = params.read(KnowledgeExportParams.class);
    String collection = RpcParams.required(request.collection(), "collection");
    return mapper.toExportResult(exportCollectionUseCase.execute(
        mapper.toExportCommand(collection, knowledge.directory(request.cwd()), request)));
  }
}
