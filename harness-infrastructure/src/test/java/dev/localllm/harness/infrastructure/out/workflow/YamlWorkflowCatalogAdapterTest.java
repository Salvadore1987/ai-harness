package dev.localllm.harness.infrastructure.out.workflow;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.application.exception.WorkflowConflictException;
import dev.localllm.harness.application.fixture.InMemoryAgentCatalogPort;
import dev.localllm.harness.application.fixture.WorkflowFixtures;
import dev.localllm.harness.application.model.StoredWorkflow;
import dev.localllm.harness.application.model.WorkflowDefinition;
import dev.localllm.harness.application.model.WorkflowName;
import dev.localllm.harness.application.model.WorkflowNode;
import dev.localllm.harness.application.model.WorkflowNodeType;
import dev.localllm.harness.application.model.WorkflowPosition;
import dev.localllm.harness.application.model.WorkflowScope;
import dev.localllm.harness.infrastructure.TestProperties;
import dev.localllm.harness.infrastructure.out.workflow.mapper.WorkflowFileMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class YamlWorkflowCatalogAdapterTest {

  private static final WorkflowName FEATURE = new WorkflowName("feature");
  private static final WorkflowName FLOW = new WorkflowName("flow");
  private static final String NODES = "nodes: {a: {type: agent}}\n";

  @TempDir
  private Path root;

  private Path global;
  private Path project;
  private YamlWorkflowCatalogAdapter adapter;

  @BeforeEach
  void setUp() {
    global = root.resolve("home").resolve("workflows");
    project = root.resolve("app");
    adapter = new YamlWorkflowCatalogAdapter(TestProperties.create(root.resolve("home"), false),
        Mappers.getMapper(WorkflowFileMapper.class));
  }

  @Test
  void save_ExampleOfTheSpec_IsValidAndKeepsEverything() throws IOException {
    // Arrange
    write(global, "feature", example());
    StoredWorkflow read = adapter.find(FEATURE, null).orElseThrow();
    WorkflowDefinition definition = read.definition();
    assertThat(read.error()).isNull();
    assertThat(definition).isNotNull();

    // Act
    String revision = adapter.save(FEATURE, definition, null, read.revision());

    // Assert
    assertThat(WorkflowFixtures.validator(new InMemoryAgentCatalogPort())
        .validate(definition, null)).isEmpty();
    StoredWorkflow again = adapter.find(FEATURE, null).orElseThrow();
    assertThat(again)
        .isEqualTo(new StoredWorkflow(
            "feature", WorkflowScope.GLOBAL, definition, null, revision, false));
    assertThat(definition.nodes().keySet()).containsExactly(
        "plan", "approve", "code", "bugs", "style", "reviews", "review");
    assertThat(definition.nodes().get("plan")).isEqualTo(new WorkflowNode(
        WorkflowNodeType.AGENT, "anthropic", "claude-opus-5-5", true,
        List.of("read_file", "list_dir", "glob", "grep"),
        "Составь план реализации. Файлы не меняй.\nЗадача: {{input}}\n"
            + "Замечания к прошлой версии плана: {{approve}}\n",
        Map.of("done", List.of("approve")), null, new WorkflowPosition(0, 0), null));
    assertThat(Files.readString(global.resolve("feature.yml")))
        .contains("    prompt: |\n      Составь план").contains("type: agent")
        .doesNotContain("null", "thinking: false");
  }

  @Test
  void save_NodeWithAnAgent_WritesItsNameWithoutAModel() throws IOException {
    // Arrange
    WorkflowDefinition definition = WorkflowFixtures.workflow(
        "a", WorkflowFixtures.agentNode("reviewer", Map.of("done", List.of("end"))));

    // Act
    adapter.save(new WorkflowName("test"), definition, project, null);

    // Assert
    StoredWorkflow read = adapter.find(new WorkflowName("test"), project).orElseThrow();
    assertThat(read.definition()).isEqualTo(definition);
    assertThat(Files.readString(project.resolve(".harness/workflows/test.yml")))
        .contains("type: agent\n    agent: reviewer\n").doesNotContain("provider", "tools");
  }

  @ParameterizedTest
  @ValueSource(strings = {"true", "no", "~", "null", "123", "1e3", "0x1F", "012", "2026-12-20",
      " leading", "trailing ", "a: b", "a #b", "#x", "- a", "@x", "*a", "&a", "!t", "%d", "|", ">",
      "'q'", "\"q\"", "{{input}}", "[a]", "tab\there", "line\n", "\nline", "  two\nlines",
      "a \nb", "a\n\n\n", "a\r\nb", "😀 ё", "back\\slash", "\u0007", "?", "-", "=", "<<"})
  void save_TextYamlCouldMisread_ComesBackUnchanged(String text) {
    // Arrange
    WorkflowDefinition definition = definition(text);

    // Act
    adapter.save(FLOW, definition, project, null);

    // Assert
    StoredWorkflow read = adapter.find(FLOW, project).orElseThrow();
    assertThat(read.error()).isNull();
    assertThat(read.definition()).isEqualTo(definition);
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', value = {
      "'# заметка\nname: flow\nnodes: {}\n'                  | true",
      "'name: flow # заметка\nnodes: {}\n'                   | true",
      "'name: flow\ndescription: \"# не комментарий\"\nnodes: {}\n' | false",
      "'name: flow\nnodes: {}\n'                             | false",
  })
  void find_File_TellsWhetherItHasComments(String content, boolean comments)
      throws IOException {
    // Arrange
    write(global, "flow", content.translateEscapes());

    // Act
    StoredWorkflow read = adapter.find(FLOW, null).orElseThrow();

    // Assert
    assertThat(read.error()).isNull();
    assertThat(read.comments()).isEqualTo(comments);
  }

  @Test
  void save_FileChangedOutside_KeepsTheFile() throws IOException {
    // Arrange
    String revision = adapter.save(FLOW, definition("first"), project, null);
    Path file = write(project.resolve(".harness/workflows"), "flow", "name: flow\n" + NODES);
    WorkflowDefinition change = definition("second");

    // Act & Assert
    assertThatThrownBy(() -> adapter.save(FLOW, change, project, revision))
        .isInstanceOf(WorkflowConflictException.class);
    assertThatThrownBy(() -> adapter.save(FLOW, change, project, null))
        .isInstanceOf(WorkflowConflictException.class);
    assertThat(Files.readString(file)).isEqualTo("name: flow\n" + NODES);
  }

  @Test
  void list_SameNameInBothScopes_ProjectHidesGlobalEvenWhenBroken() throws IOException {
    // Arrange
    Path local = project.resolve(".harness/workflows");
    write(global, "flow", "name: flow\n" + NODES);
    write(global, "other", "name: other\n" + NODES);
    write(local, "flow", "name: [oops\n");
    Files.writeString(local.resolve("notes.txt"), "x");

    // Act
    List<StoredWorkflow> visible = adapter.list(project);

    // Assert
    assertThat(visible).extracting(StoredWorkflow::name).containsExactly("flow", "other");
    assertThat(visible.getFirst().scope()).isEqualTo(WorkflowScope.PROJECT);
    assertThat(visible.getFirst().error()).startsWith("строка ");
    assertThat(adapter.list(null)).extracting(StoredWorkflow::scope)
        .containsOnly(WorkflowScope.GLOBAL);
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', value = {
      "name: flow\\nnodes: {a: {type: agent, maxVisit: 2}}            | неизвестное поле maxVisit",
      "name: flow\\nnodes:\\n  a: {type: agent}\\n  a: {type: join}    | строка",
      "name: flow\\nnodes: {a: {type: robot}}                         | строка",
      "name: flow\\nnodes: {a: {type: 0}}                             | строка",
      "name: flow\\nnodes: {a: {model: x}}                            | у узла a нет type",
      "name: flow\\nnodes: {a: ~}                                     | строка",
      "name: flow\\nnodes: {a: {type: agent, tools: [null]}}          | строка",
      "name: flow\\nnodes: {a: {type: agent, outcomes: {done: null}}}  | строка",
      "name: flow\\nnodes: {a: {type: agent, outcomes: {done: [null]}}} | строка",
      "null                                                          | файл пуст",
      "just text                                                     | строка",
      "# only a comment                                              | файл пуст",
      "name: flow\\nstart: &s a\\nnodes: {a: {type: agent, model: *s}} | ссылки YAML",
      "name: other\\nnodes: {a: {type: agent}}                        | name должен совпадать",
      "nodes: {a: {type: agent}}                                     | name должен совпадать",
      "''                                                            | файл пуст"})
  void find_FileWithAMistake_TellsWhatIsWrong(String content, String reason) throws IOException {
    // Arrange
    write(global, "flow", content.replace("\\n", "\n"));

    // Act
    StoredWorkflow workflow = adapter.find(FLOW, null).orElseThrow();

    // Assert
    assertThat(workflow.definition()).isNull();
    assertThat(workflow.error()).contains(reason);
    assertThat(workflow.revision()).hasSize(64);
  }

  @Test
  void list_FileNameThatIsNoWorkflowName_IsShownWithTheReason() throws IOException {
    // Arrange
    write(global, "My Flow", "name: My Flow\n" + NODES);

    // Act & Assert
    assertThat(adapter.list(null)).singleElement().satisfies(workflow -> {
      assertThat(workflow.name()).isEqualTo("My Flow");
      assertThat(workflow.error()).startsWith("имя файла");
    });
  }

  @Test
  void delete_ExistingFile_RemovesIt() {
    // Arrange
    adapter.save(FLOW, definition("x"), null, null);

    // Act & Assert
    assertThat(adapter.delete(FLOW, null)).isTrue();
    assertThat(adapter.delete(FLOW, null)).isFalse();
    assertThat(adapter.find(FLOW, null)).isEmpty();
  }

  private static WorkflowDefinition definition(String text) {
    return new WorkflowDefinition("flow", text, "a", Map.of("a", new WorkflowNode(
        WorkflowNodeType.AGENT, "ollama", text, false, List.of(text), text,
        Map.of("done", List.of("end"), "draft", List.of()), 3, new WorkflowPosition(1.5, -2),
        text)));
  }

  private static Path write(Path directory, String name, String content) throws IOException {
    Files.createDirectories(directory);
    return Files.writeString(directory.resolve(name + ".yml"), content);
  }

  private static String example() throws IOException {
    try (InputStream stream =
        YamlWorkflowCatalogAdapterTest.class.getResourceAsStream("/workflow/feature.yml")) {
      assertThat(stream).isNotNull();
      return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
    }
  }
}
