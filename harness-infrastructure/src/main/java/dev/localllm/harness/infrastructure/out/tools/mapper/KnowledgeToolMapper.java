package dev.localllm.harness.infrastructure.out.tools.mapper;

import java.nio.file.Path;

import org.jspecify.annotations.Nullable;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import dev.localllm.harness.application.dto.query.SearchKnowledgeCriteria;

/**
 * Builds the criteria of {@code knowledge_search}.
 */
@Mapper
public interface KnowledgeToolMapper {

  /**
   * Builds the criteria of {@code knowledge_search}.
   *
   * @param workingDirectory working directory of the call
   * @param query what the model looks for
   * @param collection collection chosen by the model, if any
   * @param limit most fragments the model wants, if given
   * @return criteria
   */
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  @Mapping(target = "query", source = "query")
  @Mapping(target = "collection", source = "collection")
  @Mapping(target = "limit", source = "limit")
  SearchKnowledgeCriteria toSearchKnowledgeCriteria(Path workingDirectory, String query,
      @Nullable String collection, @Nullable Integer limit);
}
