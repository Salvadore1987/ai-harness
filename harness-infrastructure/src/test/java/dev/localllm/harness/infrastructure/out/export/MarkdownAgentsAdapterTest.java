package dev.localllm.harness.infrastructure.out.export;

import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.AgentProblem;
import dev.localllm.harness.application.model.AgentProblem.Kind;
import dev.localllm.harness.application.model.AgentsDocument;
import dev.localllm.harness.application.model.MemoryScope;
import dev.localllm.harness.application.model.PermissionMode;
import dev.localllm.harness.application.model.StoredAgent;
import dev.localllm.harness.application.model.WorkflowScope;
import dev.localllm.harness.infrastructure.out.agents.mapper.AgentFileMapper;

import static org.assertj.core.api.Assertions.assertThat;

class MarkdownAgentsAdapterTest {

  private static final Instant NOW = Instant.parse("2026-12-24T10:00:00Z");

  private final MarkdownAgentsAdapter adapter =
      new MarkdownAgentsAdapter(Mappers.getMapper(AgentFileMapper.class), ZoneOffset.UTC);

  @Test
  void render_Agents_WritesATableAndTheRoles() {
    // Arrange
    AgentDefinition lead = new AgentDefinition("lead", "Plans | leads\nothers", "ollama", "m",
        true, List.of("a", "b"), "# Role\n```java\nint a;\n```\n", PermissionMode.MANUAL,
        MemoryScope.GLOBAL, Map.of());
    List<AgentProblem> problems = List.of(new AgentProblem(Kind.UNKNOWN_SKILL, "b"),
        new AgentProblem(Kind.IGNORED_FIELD, "tools"));
    AgentsDocument document = new AgentsDocument(Path.of("/work/app"), NOW, List.of(
        new AgentsDocument.Entry(new StoredAgent("broken", WorkflowScope.GLOBAL, Path.of("b"),
            null, "not YAML", "r"), List.of()),
        new AgentsDocument.Entry(new StoredAgent("lead", WorkflowScope.PROJECT, Path.of("l"),
            lead, null, "r"), problems)));

    // Act
    String markdown = adapter.render(document);

    // Assert
    assertThat(markdown).isEqualTo("""
        # Агенты проекта app

        Создано 2026-12-24 10:00. Документ только для чтения: harness его не импортирует.

        | Имя | Область | Описание | Провайдер и модель | Thinking | Скиллы \
        | Режим разрешений | Память |
        |---|---|---|---|---|---|---|---|
        | broken | общий | файл не читается | — | — | — | — | — |
        | lead | проекта | Plans \\| leads others | ollama m | да | a, b | default | user |

        ## broken

        Файл не читается: not YAML

        ## lead

        Проблемы:

        - нет такого скилла (b)
        - поле не применяется (tools) — предупреждение

        ````markdown
        # Role
        ```java
        int a;
        ```
        ````
        """);
  }

  @Test
  void render_NoAgentsOutsideAProject_WritesAnEmptyTable() {
    // Act
    String markdown = adapter.render(new AgentsDocument(null, NOW, List.of()));

    // Assert
    assertThat(markdown).startsWith("# Общие агенты\n")
        .endsWith("|---|---|---|---|---|---|---|---|\n");
  }
}
