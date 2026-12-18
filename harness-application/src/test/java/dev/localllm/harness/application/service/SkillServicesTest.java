package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.application.dto.query.ExpandSkillCriteria;
import dev.localllm.harness.application.dto.query.ListSkillsCriteria;
import dev.localllm.harness.application.dto.query.LoadSkillCriteria;
import dev.localllm.harness.application.dto.result.ExpandedSkillResult;
import dev.localllm.harness.application.dto.result.SkillContentResult;
import dev.localllm.harness.application.dto.result.SkillSummaryResult;
import dev.localllm.harness.application.exception.SkillNotFoundException;
import dev.localllm.harness.application.fixture.FakeInstructionsPort;
import dev.localllm.harness.application.fixture.InMemorySkillCatalogPort;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.SkillSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

class SkillServicesTest {

  private static final Path CWD = Path.of("/work/project");

  private final InMemorySkillCatalogPort skills = new InMemorySkillCatalogPort()
      .global("review", "Review a change", "Глобальные шаги")
      .global("commit-message", "Write a commit message", "Шаги коммита")
      .project(CWD, "review", "Review this project", "Шаги проекта");
  private final TurnApplicationMapper mapper = Mappers.getMapper(TurnApplicationMapper.class);

  @Test
  void listSkills_Project_ProjectSkillReplacesGlobalOne() {
    // Arrange
    ListSkillsQueryService service = new ListSkillsQueryService(skills.catalog(), mapper);

    // Act
    List<SkillSummaryResult> result = service.execute(new ListSkillsCriteria(CWD));

    // Assert
    assertThat(result).extracting(SkillSummaryResult::name, SkillSummaryResult::source)
        .containsExactly(
            tuple("commit-message", SkillSource.GLOBAL),
            tuple("review", SkillSource.PROJECT));
    assertThat(result.get(1).path()).isEqualTo(CWD.resolve(".harness/skills/review"));
  }

  @Test
  void listSkills_Chat_SeesOnlyGlobalSkills() {
    // Arrange
    ListSkillsQueryService service = new ListSkillsQueryService(skills.catalog(), mapper);

    // Act
    List<SkillSummaryResult> result =
        service.execute(new ListSkillsCriteria(FakeInstructionsPort.CHATS));

    // Assert
    assertThat(result).extracting(SkillSummaryResult::description)
        .containsExactly("Write a commit message", "Review a change");
  }

  @Test
  void loadSkill_NameWithSlash_ReturnsBodyAndFiles() {
    // Arrange
    LoadSkillQueryService service = new LoadSkillQueryService(skills.catalog(), mapper);

    // Act
    SkillContentResult result = service.execute(new LoadSkillCriteria(CWD, "/review"));

    // Assert
    assertThat(result.name()).isEqualTo("review");
    assertThat(result.body()).isEqualTo("Шаги проекта");
    assertThat(result.files()).containsExactly("template.md");
  }

  @Test
  void loadSkill_Unknown_Throws() {
    // Arrange
    LoadSkillQueryService service = new LoadSkillQueryService(skills.catalog(), mapper);

    // Act & Assert
    assertThatThrownBy(() -> service.execute(new LoadSkillCriteria(CWD, "deploy")))
        .isInstanceOf(SkillNotFoundException.class)
        .hasMessageContaining("deploy");
  }

  @Test
  void expandSkill_WithArguments_PutsTheCallBeforeTheInstructions() {
    // Arrange
    ExpandSkillQueryService service = new ExpandSkillQueryService(skills.catalog(), mapper);

    // Act
    ExpandedSkillResult result =
        service.execute(new ExpandSkillCriteria(CWD, "commit-message", "  для фикса  "));

    // Assert
    assertThat(result.text()).isEqualTo("/commit-message для фикса\n\n"
        + "Follow the skill \"commit-message\" for the request above. Its folder: "
        + "/harness/skills/commit-message\n\nШаги коммита");
  }

  @Test
  void expandSkill_WithoutArguments_StartsWithTheBareCall() {
    // Arrange
    ExpandSkillQueryService service = new ExpandSkillQueryService(skills.catalog(), mapper);

    // Act
    ExpandedSkillResult result = service.execute(new ExpandSkillCriteria(CWD, "review", ""));

    // Assert
    assertThat(result.text()).startsWith("/review\n\nFollow the skill \"review\"")
        .endsWith("Шаги проекта");
  }
}
