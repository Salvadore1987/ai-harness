package dev.localllm.harness.infrastructure.out.tools;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mapstruct.factory.Mappers;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;

import dev.localllm.harness.application.dto.query.SearchKnowledgeCriteria;
import dev.localllm.harness.application.dto.result.KnowledgeHitResult;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.port.in.SearchKnowledgeQuery;
import dev.localllm.harness.infrastructure.TestProperties;
import dev.localllm.harness.infrastructure.out.mcp.McpTestSupport;
import dev.localllm.harness.infrastructure.out.tools.mapper.KnowledgeToolMapper;
import dev.localllm.harness.infrastructure.out.tools.mapper.ToolSpecSpringAiMapper;

import static org.assertj.core.api.Assertions.assertThat;

class KnowledgeToolsTest {

  private static final Path PROJECT = Path.of("/work/app");

  @TempDir
  private Path root;

  private final List<SearchKnowledgeCriteria> searched = new ArrayList<>();

  @Test
  void search_OnlyQuery_ReturnsFragmentsWithSourceAndLines() {
    // Arrange
    KnowledgeHitResult hit =
        new KnowledgeHitResult("docs", "/docs/a.md", 3, 7, "Title", 0.876, "Текст");

    // Act
    ToolResult result = call("{\"query\":\"вопрос\"}", List.of(hit, hit));

    // Assert
    String fragment = "[docs] /docs/a.md, lines 3-7, similarity 0.88\nТекст";
    assertThat(result.error()).isFalse();
    assertThat(result.output()).isEqualTo(fragment + "\n\n" + fragment);
    assertThat(searched).containsExactly(
        new SearchKnowledgeCriteria(PROJECT, "вопрос", null, null));
  }

  @Test
  void search_CollectionAndLimitWithoutHits_PassesThemAndSaysNothingFound() {
    // Act
    ToolResult result =
        call("{\"query\":\"q\",\"collection\":\"docs\",\"limit\":3}", List.of());

    // Assert
    assertThat(result.output()).isEqualTo("Nothing found in the knowledge base.");
    assertThat(searched).containsExactly(new SearchKnowledgeCriteria(PROJECT, "q", "docs", 3));
  }

  private ToolResult call(String argumentsJson, List<KnowledgeHitResult> hits) {
    KnowledgeTools tools = new KnowledgeTools(criteria -> {
      searched.add(criteria);
      return hits;
    }, Mappers.getMapper(KnowledgeToolMapper.class));
    SpringAiToolExecutorAdapter executor = new SpringAiToolExecutorAdapter(
        List.of(MethodToolCallbackProvider.builder().toolObjects(tools).build()),
        McpTestSupport.noServers(), Mappers.getMapper(ToolSpecSpringAiMapper.class),
        TestProperties.create(root, false));
    return executor.execute(new ToolCall("c1", SearchKnowledgeQuery.TOOL_NAME, argumentsJson),
        SessionId.newId(), PROJECT, null);
  }
}
