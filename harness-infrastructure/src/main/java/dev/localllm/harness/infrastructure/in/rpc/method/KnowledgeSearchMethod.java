package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.SearchKnowledgeQuery;
import dev.localllm.harness.infrastructure.in.rpc.RpcKnowledge;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeSearchParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcKnowledgeMapper;

/**
 * {@code knowledge.search}: finds fragments of the enabled collections by meaning.
 */
@Component
public class KnowledgeSearchMethod implements RpcMethod {

  private final SearchKnowledgeQuery searchKnowledgeQuery;
  private final RpcKnowledge knowledge;
  private final RpcKnowledgeMapper mapper;

  /**
   * Creates the method.
   *
   * @param searchKnowledgeQuery searches the collections
   * @param knowledge directory, jobs and notifications
   * @param mapper converts params and results
   */
  public KnowledgeSearchMethod(SearchKnowledgeQuery searchKnowledgeQuery,
      RpcKnowledge knowledge,
      RpcKnowledgeMapper mapper) {
    this.searchKnowledgeQuery = searchKnowledgeQuery;
    this.knowledge = knowledge;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "knowledge.search";
  }

  @Override
  public Object invoke(RpcParams params) {
    KnowledgeSearchParams request = params.read(KnowledgeSearchParams.class);
    String query = RpcParams.required(request.query(), "query");
    return mapper.toSearchResult(searchKnowledgeQuery.execute(
        mapper.toSearchCriteria(query, knowledge.directory(request.cwd()), request)));
  }
}
