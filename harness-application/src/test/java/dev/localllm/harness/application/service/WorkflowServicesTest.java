package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.application.dto.command.DeleteWorkflowCommand;
import dev.localllm.harness.application.dto.command.SaveWorkflowCommand;
import dev.localllm.harness.application.dto.query.GetWorkflowCriteria;
import dev.localllm.harness.application.dto.query.ListWorkflowsCriteria;
import dev.localllm.harness.application.dto.query.ValidateWorkflowCriteria;
import dev.localllm.harness.application.dto.result.SavedWorkflowResult;
import dev.localllm.harness.application.dto.result.WorkflowResult;
import dev.localllm.harness.application.dto.result.WorkflowSummaryResult;
import dev.localllm.harness.application.exception.InvalidWorkflowNameException;
import dev.localllm.harness.application.exception.WorkflowConflictException;
import dev.localllm.harness.application.exception.WorkflowNotFoundException;
import dev.localllm.harness.application.exception.WorkflowRequiresProjectException;
import dev.localllm.harness.application.fixture.FakeInstructionsPort;
import dev.localllm.harness.application.fixture.FakeProjectDirectoryPort;
import dev.localllm.harness.application.fixture.InMemoryAgentCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryWorkflowCatalogPort;
import dev.localllm.harness.application.fixture.WorkflowFixtures;
import dev.localllm.harness.application.mapper.WorkflowApplicationMapper;
import dev.localllm.harness.application.model.WorkflowDefinition;
import dev.localllm.harness.application.model.WorkflowProblem;
import dev.localllm.harness.application.model.WorkflowProblem.Kind;
import dev.localllm.harness.application.model.WorkflowScope;

import static dev.localllm.harness.application.fixture.WorkflowFixtures.agentTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WorkflowServicesTest {

  private static final Path APP = Path.of("/work/app");
  private static final Path OTHER = Path.of("/work/other");
  private static final WorkflowProblem BAD_TARGET =
      new WorkflowProblem(Kind.UNKNOWN_TARGET, "a", "x");

  private final InMemoryWorkflowCatalogPort port = new InMemoryWorkflowCatalogPort();
  private final InMemoryAgentCatalogPort agents = new InMemoryAgentCatalogPort();
  private final WorkflowCatalog catalog = new WorkflowCatalog(new FakeProjectDirectoryPort());
  private final WorkflowValidator validator = WorkflowFixtures.validator(agents);
  private final WorkflowApplicationMapper mapper =
      Mappers.getMapper(WorkflowApplicationMapper.class);
  private final SaveWorkflowService save =
      new SaveWorkflowService(catalog, port, validator, mapper);
  private final ListWorkflowsQueryService list =
      new ListWorkflowsQueryService(catalog, port, validator, mapper);
  private final GetWorkflowQueryService get =
      new GetWorkflowQueryService(catalog, port, validator, mapper);
  private final DeleteWorkflowService delete = new DeleteWorkflowService(catalog, port);

  @Test
  void save_Draft_StoresItAndReportsItsMistakes() {
    // Arrange
    WorkflowDefinition draft = definition("flow", "Draft", "end", "x");

    // Act
    SavedWorkflowResult saved = save(draft, WorkflowScope.PROJECT, APP, null);

    // Assert
    assertThat(saved.problems()).containsExactly(BAD_TARGET);
    WorkflowResult read = get.execute(
        new GetWorkflowCriteria("flow", WorkflowScope.PROJECT, APP));
    assertThat(read).isEqualTo(new WorkflowResult("flow", WorkflowScope.PROJECT, draft, null,
        saved.revision(), Map.of(), List.of(BAD_TARGET), false));
  }

  @Test
  void save_OverAnotherRevision_IsRefused() {
    // Arrange
    save(definition("flow", "First", "end"), WorkflowScope.GLOBAL, APP, null);

    // Act & Assert
    assertThatThrownBy(
        () -> save(definition("flow", "Second", "end"), WorkflowScope.GLOBAL, APP, null))
        .isInstanceOf(WorkflowConflictException.class);
  }

  @Test
  void save_NameWithAPath_IsRefused() {
    // Act & Assert
    assertThatThrownBy(
        () -> save(definition("../evil", "x", "end"), WorkflowScope.GLOBAL, APP, null))
        .isInstanceOf(InvalidWorkflowNameException.class);
  }

  @Test
  void save_ProjectWorkflowInAChat_IsRefused() {
    // Act & Assert
    assertThatThrownBy(() -> save(definition("flow", "x", "end"), WorkflowScope.PROJECT,
        FakeInstructionsPort.CHATS, null)).isInstanceOf(WorkflowRequiresProjectException.class);
  }

  @Test
  void list_SameNameAndBrokenFile_PrefersTheProjectAndKeepsTheError() {
    // Arrange
    save(definition("flow", "Global", "end"), WorkflowScope.GLOBAL, APP, null);
    save(definition("flow", "Project", "end", "x"), WorkflowScope.PROJECT, APP, null);
    port.addBroken("bad", "not YAML");

    // Act
    List<WorkflowSummaryResult> inProject = list.execute(new ListWorkflowsCriteria(APP));
    List<WorkflowSummaryResult> elsewhere = list.execute(new ListWorkflowsCriteria(OTHER));

    // Assert
    WorkflowSummaryResult broken =
        new WorkflowSummaryResult("bad", null, WorkflowScope.GLOBAL, 0, "not YAML");
    assertThat(inProject).containsExactly(broken,
        new WorkflowSummaryResult("flow", "Project", WorkflowScope.PROJECT, 1, null));
    assertThat(elsewhere).containsExactly(broken,
        new WorkflowSummaryResult("flow", "Global", WorkflowScope.GLOBAL, 0, null));
  }

  @Test
  void get_BrokenFile_ReturnsTheReason() {
    // Arrange
    port.addBroken("bad", "not YAML");

    // Act
    WorkflowResult result =
        get.execute(new GetWorkflowCriteria("bad", WorkflowScope.GLOBAL, APP));

    // Assert
    assertThat(result).isEqualTo(new WorkflowResult(
        "bad", WorkflowScope.GLOBAL, null, "not YAML", "broken", Map.of(), List.of(), false));
  }

  @Test
  void delete_ExistingWorkflow_RemovesItOnce() {
    // Arrange
    save(definition("flow", "x", "end"), WorkflowScope.GLOBAL, APP, null);
    DeleteWorkflowCommand command =
        new DeleteWorkflowCommand("flow", WorkflowScope.GLOBAL, APP);

    // Act
    boolean first = delete.execute(command);
    boolean second = delete.execute(command);

    // Assert
    assertThat(first).isTrue();
    assertThat(second).isFalse();
    assertThatThrownBy(
        () -> get.execute(new GetWorkflowCriteria("flow", WorkflowScope.GLOBAL, APP)))
        .isInstanceOf(WorkflowNotFoundException.class);
  }

  @Test
  void validate_Draft_ReturnsItsMistakes() {
    // Arrange
    ValidateWorkflowQueryService validate = new ValidateWorkflowQueryService(validator);

    // Act & Assert
    assertThat(validate.execute(
        new ValidateWorkflowCriteria(definition("flow", "x", "end", "x"), null)))
        .containsExactly(BAD_TARGET);
  }

  @Test
  void saveListGetAndValidate_ProjectAgent_LookForItInTheProject() {
    // Arrange
    agents.save(WorkflowFixtures.agentDefinition("local", null), APP, null);
    WorkflowDefinition flow = WorkflowFixtures.workflow(
        "a", WorkflowFixtures.agentNode("local", Map.of("done", List.of("end"))));
    WorkflowProblem unknown = new WorkflowProblem(Kind.UNKNOWN_AGENT, "a", "local");
    ValidateWorkflowQueryService validate = new ValidateWorkflowQueryService(validator);

    // Act
    SavedWorkflowResult saved = save(flow, WorkflowScope.GLOBAL, APP, null);
    WorkflowResult inProject =
        get.execute(new GetWorkflowCriteria("test", WorkflowScope.GLOBAL, APP));
    WorkflowResult elsewhere =
        get.execute(new GetWorkflowCriteria("test", WorkflowScope.GLOBAL, OTHER));

    // Assert
    assertThat(saved.problems()).isEmpty();
    assertThat(inProject.problems()).isEmpty();
    assertThat(inProject.agents()).containsOnlyKeys("local");
    assertThat(elsewhere.problems()).containsExactly(unknown);
    assertThat(elsewhere.agents()).isEmpty();
    assertThat(list.execute(new ListWorkflowsCriteria(APP)).getFirst().problems()).isZero();
    assertThat(list.execute(new ListWorkflowsCriteria(OTHER)).getFirst().problems()).isEqualTo(1);
    assertThat(validate.execute(new ValidateWorkflowCriteria(flow, APP))).isEmpty();
    assertThat(validate.execute(new ValidateWorkflowCriteria(flow, null)))
        .containsExactly(unknown);
  }

  private SavedWorkflowResult save(WorkflowDefinition definition, WorkflowScope scope, Path cwd,
      @Nullable String revision) {
    return save.execute(new SaveWorkflowCommand(definition, scope, cwd, revision));
  }

  private static WorkflowDefinition definition(String name, String description,
      String... targets) {
    return new WorkflowDefinition(name, description, "a", Map.of("a", agentTo(targets)));
  }
}
