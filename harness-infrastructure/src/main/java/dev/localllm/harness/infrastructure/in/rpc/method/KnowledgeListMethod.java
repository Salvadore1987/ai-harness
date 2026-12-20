package dev.localllm.harness.infrastructure.in.rpc.method;

import java.nio.file.Path;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.ListCollectionsQuery;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeListParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcKnowledgeMapper;

/**
 * {@code knowledge.list}: lists the collections a session sees, or all of them.
 */
@Component
public class KnowledgeListMethod implements RpcMethod {

  private final ListCollectionsQuery listCollectionsQuery;
  private final RpcKnowledgeMapper mapper;

  /**
   * Creates the method.
   *
   * @param listCollectionsQuery lists the collections
   * @param mapper converts params and results
   */
  public KnowledgeListMethod(ListCollectionsQuery listCollectionsQuery,
      RpcKnowledgeMapper mapper) {
    this.listCollectionsQuery = listCollectionsQuery;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "knowledge.list";
  }

  @Override
  public Object invoke(RpcParams params) {
    KnowledgeListParams request = params.read(KnowledgeListParams.class);
    Path cwd = request.cwd() == null ? null : RpcParams.directory(request.cwd());
    return mapper.toListResult(listCollectionsQuery.execute(mapper.toListCriteria(cwd)));
  }
}
