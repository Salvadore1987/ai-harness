package dev.localllm.harness.infrastructure.in.rpc.method;

import java.nio.file.Path;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.dto.result.ImportedCollectionResult;
import dev.localllm.harness.application.port.in.ImportCollectionUseCase;
import dev.localllm.harness.infrastructure.in.rpc.RpcKnowledge;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeImportParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcKnowledgeMapper;

/**
 * {@code knowledge.import}: creates a collection from an exported bundle; answers when it is
 * done, with {@code knowledge.progress} notifications while the text is embedded again.
 */
@Component
public class KnowledgeImportMethod implements RpcMethod {

  private final ImportCollectionUseCase importCollectionUseCase;
  private final RpcKnowledge knowledge;
  private final RpcKnowledgeMapper mapper;

  /**
   * Creates the method.
   *
   * @param importCollectionUseCase creates the collection
   * @param knowledge directory, jobs and notifications
   * @param mapper converts params and results
   */
  public KnowledgeImportMethod(ImportCollectionUseCase importCollectionUseCase,
      RpcKnowledge knowledge,
      RpcKnowledgeMapper mapper) {
    this.importCollectionUseCase = importCollectionUseCase;
    this.knowledge = knowledge;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "knowledge.import";
  }

  @Override
  public Object invoke(RpcParams params) {
    KnowledgeImportParams request = params.read(KnowledgeImportParams.class);
    String path = RpcParams.required(request.path(), "path");
    Path cwd = knowledge.directory(request.cwd());
    ImportedCollectionResult result = knowledge.run(
        () -> importCollectionUseCase.execute(mapper.toImportCommand(cwd, path)));
    knowledge.changed(result.collection(), RpcKnowledge.SAVED);
    return mapper.toImportResult(result);
  }
}
