package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.application.dto.command.DeleteAgentCommand;
import dev.localllm.harness.application.dto.command.SaveAgentCommand;
import dev.localllm.harness.application.dto.query.GetAgentCriteria;
import dev.localllm.harness.application.dto.query.ListAgentsCriteria;
import dev.localllm.harness.application.dto.query.ValidateAgentCriteria;
import dev.localllm.harness.application.dto.result.AgentResult;
import dev.localllm.harness.application.dto.result.AgentSummaryResult;
import dev.localllm.harness.application.dto.result.SavedAgentResult;
import dev.localllm.harness.application.exception.AgentConflictException;
import dev.localllm.harness.application.exception.AgentNotFoundException;
import dev.localllm.harness.application.exception.AgentRequiresProjectException;
import dev.localllm.harness.application.exception.InvalidAgentNameException;
import dev.localllm.harness.application.fixture.FakeInstructionsPort;
import dev.localllm.harness.application.fixture.FakeProjectDirectoryPort;
import dev.localllm.harness.application.fixture.FakeProviderCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryAgentCatalogPort;
import dev.localllm.harness.application.fixture.InMemorySkillCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryWorkflowCatalogPort;
import dev.localllm.harness.application.fixture.WorkflowFixtures;
import dev.localllm.harness.application.mapper.AgentApplicationMapper;
import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.AgentName;
import dev.localllm.harness.application.model.AgentProblem;
import dev.localllm.harness.application.model.AgentProblem.Kind;
import dev.localllm.harness.application.model.AgentProfile;
import dev.localllm.harness.application.model.MemoryScope;
import dev.localllm.harness.application.model.PermissionMode;
import dev.localllm.harness.application.model.WorkflowDefinition;
import dev.localllm.harness.application.model.WorkflowName;
import dev.localllm.harness.application.model.WorkflowScope;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AgentServicesTest {

  private static final Path APP = Path.of("/work/app");
  private static final Path OTHER = Path.of("/work/other");
  private static final AgentName FLOW = new AgentName("flow");

  private final InMemoryAgentCatalogPort port = new InMemoryAgentCatalogPort();
  private final InMemoryWorkflowCatalogPort workflows = new InMemoryWorkflowCatalogPort();
  private final AgentCatalog catalog = new AgentCatalog(port, new FakeProjectDirectoryPort());
  private final AgentValidator validator = new AgentValidator(
      new FakeProviderCatalogPort(FakeProviderCatalogPort.OLLAMA,
          FakeProviderCatalogPort.ANTHROPIC_UNAVAILABLE),
      new InMemorySkillCatalogPort().global("common", "d", "b").project(APP, "local", "d", "b")
          .catalog());
  private final AgentApplicationMapper mapper = Mappers.getMapper(AgentApplicationMapper.class);
  private final SaveAgentService save = new SaveAgentService(catalog, port, validator, mapper);
  private final ListAgentsQueryService list =
      new ListAgentsQueryService(catalog, validator, mapper);
  private final GetAgentQueryService get =
      new GetAgentQueryService(catalog, port, validator,
          new WorkflowCatalog(new FakeProjectDirectoryPort()), workflows, mapper);
  private final DeleteAgentService delete = new DeleteAgentService(catalog, port);

  @ParameterizedTest
  @EnumSource(WorkflowScope.class)
  void agent_InEachScope_IsCreatedReadChangedAndDeleted(WorkflowScope scope) {
    // Arrange
    GetAgentCriteria criteria = new GetAgentCriteria("flow", scope, APP);
    DeleteAgentCommand command = new DeleteAgentCommand("flow", scope, APP);
    AgentDefinition changed = agent("flow", "Changed", "");

    // Act
    SavedAgentResult created = save(agent("flow", "First", "ollama"), scope, APP, null);
    SavedAgentResult updated = save(changed, scope, APP, created.revision());
    AgentResult read = get.execute(criteria);
    boolean first = delete.execute(command);
    boolean second = delete.execute(command);

    // Assert
    List<AgentProblem> problems = List.of(new AgentProblem(Kind.FIELD_REQUIRED, "provider"));
    assertThat(created.problems()).isEmpty();
    assertThat(updated.problems()).isEqualTo(problems);
    assertThat(read).isEqualTo(
        new AgentResult("flow", scope, changed, null, updated.revision(), List.of(), problems));
    assertThat(first).isTrue();
    assertThat(second).isFalse();
    assertThatThrownBy(() -> get.execute(criteria)).isInstanceOf(AgentNotFoundException.class);
  }

  @Test
  void save_OverAnotherRevision_IsRefused() {
    // Arrange
    save(agent("flow", "First", "ollama"), WorkflowScope.GLOBAL, APP, null);
    AgentDefinition second = agent("flow", "Second", "ollama");

    // Act & Assert
    assertThatThrownBy(() -> save(second, WorkflowScope.GLOBAL, APP, null))
        .isInstanceOf(AgentConflictException.class);
  }

  @Test
  void save_NameWithAPath_IsRefused() {
    // Arrange
    AgentDefinition evil = agent("../evil", "x", "ollama");

    // Act & Assert
    assertThatThrownBy(() -> save(evil, WorkflowScope.GLOBAL, APP, null))
        .isInstanceOf(InvalidAgentNameException.class);
  }

  @Test
  void save_ProjectAgentInAChat_IsRefused() {
    // Arrange
    AgentDefinition agent = agent("flow", "x", "ollama");

    // Act & Assert
    assertThatThrownBy(
        () -> save(agent, WorkflowScope.PROJECT, FakeInstructionsPort.CHATS, null))
        .isInstanceOf(AgentRequiresProjectException.class);
  }

  @Test
  void list_SameNameInBothScopes_MarksTheGlobalOneAsOverridden() {
    // Arrange
    save(agent("flow", "Global", "ollama"), WorkflowScope.GLOBAL, APP, null);
    save(agent("flow", "Project", "gone"), WorkflowScope.PROJECT, APP, null);
    port.addBroken("bad", "not YAML");

    // Act
    List<AgentSummaryResult> inProject = list.execute(new ListAgentsCriteria(APP));
    List<AgentSummaryResult> elsewhere = list.execute(new ListAgentsCriteria(OTHER));

    // Assert
    AgentSummaryResult broken =
        new AgentSummaryResult("bad", null, WorkflowScope.GLOBAL,
        InMemoryAgentCatalogPort.file("bad", null), false, 0, "not YAML");
    assertThat(inProject).containsExactly(broken,
        new AgentSummaryResult("flow", "Project", WorkflowScope.PROJECT,
            InMemoryAgentCatalogPort.file("flow", APP), false, 1, null),
        new AgentSummaryResult("flow", "Global", WorkflowScope.GLOBAL,
            InMemoryAgentCatalogPort.file("flow", null), true, 0, null));
    assertThat(elsewhere).containsExactly(broken,
        new AgentSummaryResult("flow", "Global", WorkflowScope.GLOBAL,
            InMemoryAgentCatalogPort.file("flow", null), false, 0, null));
  }

  @Test
  void list_AgentWithAWarning_CountsNoProblem() {
    // Arrange
    save(withExtra(Map.of("tools", "Read")), WorkflowScope.GLOBAL, APP, null);

    // Act & Assert
    assertThat(list.execute(new ListAgentsCriteria(APP))).singleElement()
        .extracting(AgentSummaryResult::problems).isEqualTo(0);
  }

  @Test
  void resolve_SameNameInBothScopes_PrefersTheProject() {
    // Arrange
    save(agent("flow", "Global", "ollama"), WorkflowScope.GLOBAL, APP, null);
    save(agent("flow", "Project", "ollama"), WorkflowScope.PROJECT, APP, null);

    // Act & Assert
    assertThat(catalog.resolve(FLOW, APP).scope()).isEqualTo(WorkflowScope.PROJECT);
    assertThat(catalog.resolve(FLOW, OTHER).scope()).isEqualTo(WorkflowScope.GLOBAL);
    assertThat(catalog.resolve(FLOW, FakeInstructionsPort.CHATS).scope())
        .isEqualTo(WorkflowScope.GLOBAL);
    assertThat(catalog.resolve(FLOW, null).scope()).isEqualTo(WorkflowScope.GLOBAL);
  }

  @Test
  void resolve_UnknownName_Fails() {
    // Act & Assert
    assertThatThrownBy(() -> catalog.resolve(FLOW, APP))
        .isInstanceOf(AgentNotFoundException.class);
  }

  @Test
  void get_WithoutAScope_ReadsTheAgentTheSessionUses() {
    // Arrange
    save(agent("flow", "Global", "ollama"), WorkflowScope.GLOBAL, APP, null);
    save(agent("flow", "Project", "ollama"), WorkflowScope.PROJECT, APP, null);

    // Act & Assert
    assertThat(get.execute(new GetAgentCriteria("flow", null, APP)).scope())
        .isEqualTo(WorkflowScope.PROJECT);
    assertThat(get.execute(new GetAgentCriteria("flow", null, OTHER)).scope())
        .isEqualTo(WorkflowScope.GLOBAL);
  }

  @Test
  void get_AgentOfWorkflows_NamesThoseTheProjectSees() {
    // Arrange
    save(agent("flow", "x", "ollama"), WorkflowScope.GLOBAL, APP, null);
    WorkflowDefinition uses = WorkflowFixtures.workflow(
        "a", WorkflowFixtures.agentNode("flow", Map.of("done", List.of("end"))));
    workflows.save(new WorkflowName("shared"), uses, null, null);
    workflows.save(new WorkflowName("own"), uses, APP, null);
    workflows.save(new WorkflowName("other"),
        WorkflowFixtures.workflow("a", WorkflowFixtures.agentTo("end")), null, null);
    workflows.addBroken("bad", "not YAML");

    // Act & Assert
    assertThat(get.execute(new GetAgentCriteria("flow", null, APP)).workflows())
        .containsExactly("own", "shared");
    assertThat(get.execute(new GetAgentCriteria("flow", null, OTHER)).workflows())
        .containsExactly("shared");
  }

  @Test
  void get_BrokenFile_ReturnsTheReason() {
    // Arrange
    port.addBroken("bad", "not YAML");

    // Act
    AgentResult result = get.execute(new GetAgentCriteria("bad", WorkflowScope.GLOBAL, APP));

    // Assert
    assertThat(result).isEqualTo(new AgentResult(
        "bad", WorkflowScope.GLOBAL, null, "not YAML", "broken", List.of(), List.of()));
  }

  @Test
  void validate_EmptyDraft_NamesTheMissingFields() {
    // Arrange
    AgentDefinition draft = new AgentDefinition(
        "", " ", "", "", false, List.of(), "", null, null, Map.of());

    // Act & Assert
    assertThat(validate(draft, APP)).containsExactly(
        new AgentProblem(Kind.INVALID_NAME, ""),
        new AgentProblem(Kind.FIELD_REQUIRED, "description"),
        new AgentProblem(Kind.FIELD_REQUIRED, "provider"),
        new AgentProblem(Kind.FIELD_REQUIRED, "model"));
  }

  @Test
  void validate_Provider_MustBeConfiguredButNotAvailable() {
    // Act & Assert
    assertThat(validate(agent("flow", "x", "anthropic"), APP)).isEmpty();
    assertThat(validate(agent("flow", "x", "Not An Id"), APP))
        .containsExactly(new AgentProblem(Kind.UNKNOWN_PROVIDER, "Not An Id"));
  }

  @Test
  void validate_Skills_MustBeVisibleInTheSession() {
    // Arrange
    AgentDefinition agent = new AgentDefinition("flow", "x", "ollama", "m", false,
        List.of("common", "local", "gone", "gone"), "", null, null, Map.of());

    // Act & Assert
    assertThat(validate(agent, APP))
        .containsExactly(new AgentProblem(Kind.UNKNOWN_SKILL, "gone"));
    assertThat(validate(agent, OTHER)).containsExactly(
        new AgentProblem(Kind.UNKNOWN_SKILL, "local"),
        new AgentProblem(Kind.UNKNOWN_SKILL, "gone"));
  }

  @Test
  void validate_UnknownValues_AreProblemsUnlessAKnownOneIsSet() {
    // Arrange
    Map<String, Object> extra = Map.of("permissionMode", "dontAsk", "memory", "local");
    AgentDefinition corrected = new AgentDefinition("flow", "x", "ollama", "m", false,
        List.of(), "", PermissionMode.PLAN, MemoryScope.GLOBAL, extra);

    // Act & Assert
    assertThat(validate(withExtra(extra), APP)).containsExactly(
        new AgentProblem(Kind.INVALID_VALUE, "permissionMode"),
        new AgentProblem(Kind.INVALID_VALUE, "memory"));
    assertThat(validate(corrected, APP)).isEmpty();
  }

  @Test
  void validate_Tools_IsAWarningOnly() {
    // Act
    List<AgentProblem> problems =
        validate(withExtra(Map.of("tools", "Read", "color", "blue")), APP);

    // Assert
    assertThat(problems).containsExactly(new AgentProblem(Kind.IGNORED_FIELD, "tools"));
    assertThat(problems).noneMatch(AgentProblem::blocking);
  }

  @Test
  void toProfile_Agent_GetsAllToolsAndItsRole() {
    // Arrange
    AgentDefinition agent = new AgentDefinition("flow", "x", "ollama", "m", true,
        List.of("review"), "role", PermissionMode.PLAN, MemoryScope.PROJECT, Map.of());

    // Act
    AgentProfile profile = Mappers.getMapper(AgentApplicationMapper.class).toProfile(agent);

    // Assert
    assertThat(profile).isEqualTo(new AgentProfile("ollama", "m", true, null, List.of("review"),
        "role", new AgentName("flow"), PermissionMode.PLAN, MemoryScope.PROJECT));
  }

  private List<AgentProblem> validate(AgentDefinition agent, Path workingDirectory) {
    return new ValidateAgentQueryService(validator)
        .execute(new ValidateAgentCriteria(agent, workingDirectory));
  }

  private SavedAgentResult save(AgentDefinition agent, WorkflowScope scope, Path cwd,
      @Nullable String revision) {
    return save.execute(new SaveAgentCommand(agent, scope, cwd, revision));
  }

  private static AgentDefinition agent(String name, String description, String provider) {
    return new AgentDefinition(name, description, provider, "m", false, List.of(), "role", null,
        null, Map.of());
  }

  private static AgentDefinition withExtra(Map<String, Object> extra) {
    return new AgentDefinition("flow", "x", "ollama", "m", false, List.of(), "", null, null,
        extra);
  }
}
