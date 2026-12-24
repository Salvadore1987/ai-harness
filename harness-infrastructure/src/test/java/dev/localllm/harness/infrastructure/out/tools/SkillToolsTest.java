package dev.localllm.harness.infrastructure.out.tools;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mapstruct.factory.Mappers;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;

import dev.localllm.harness.application.fixture.InMemorySkillCatalogPort;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.service.LoadSkillQueryService;
import dev.localllm.harness.infrastructure.TestProperties;
import dev.localllm.harness.infrastructure.out.mcp.McpTestSupport;
import dev.localllm.harness.infrastructure.out.tools.mapper.SkillToolMapper;
import dev.localllm.harness.infrastructure.out.tools.mapper.ToolSpecSpringAiMapper;

import static org.assertj.core.api.Assertions.assertThat;

class SkillToolsTest {

  private static final Path PROJECT = Path.of("/work/app");

  @TempDir
  private Path root;

  private final InMemorySkillCatalogPort skills = new InMemorySkillCatalogPort()
      .project(PROJECT, "review", "Review a change", "1. Прочитай diff");
  private SpringAiToolExecutorAdapter executor;

  @BeforeEach
  void setUp() {
    SkillTools tools = new SkillTools(
        new LoadSkillQueryService(skills.catalog(),
            Mappers.getMapper(TurnApplicationMapper.class)),
        Mappers.getMapper(SkillToolMapper.class));
    executor = new SpringAiToolExecutorAdapter(
        List.of(MethodToolCallbackProvider.builder().toolObjects(tools).build()),
        McpTestSupport.noServers(), Mappers.getMapper(ToolSpecSpringAiMapper.class),
        TestProperties.create(root, false));
  }

  @Test
  void skill_KnownName_ReturnsInstructionsFolderAndFiles() {
    // Act
    ToolResult result = call("{\"name\":\"review\"}");

    // Assert
    assertThat(result.error()).isFalse();
    assertThat(result.output()).isEqualTo("Skill review, folder "
        + PROJECT.resolve(".harness/skills/review")
        + "\n\n1. Прочитай diff\n\nOther files of the skill folder:\n- template.md");
  }

  @Test
  void skill_UnknownName_ReturnsError() {
    // Act
    ToolResult result = call("{\"name\":\"deploy\"}");

    // Assert
    assertThat(result.error()).isTrue();
    assertThat(result.output()).contains("No skill named deploy");
  }

  private ToolResult call(String argumentsJson) {
    return executor.execute(new ToolCall("c1", "skill", argumentsJson), SessionId.newId(),
        PROJECT, null);
  }
}
