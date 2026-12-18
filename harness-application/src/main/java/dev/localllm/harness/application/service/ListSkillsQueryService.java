package dev.localllm.harness.application.service;

import java.util.List;

import dev.localllm.harness.application.dto.query.ListSkillsCriteria;
import dev.localllm.harness.application.dto.result.SkillSummaryResult;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.port.in.ListSkillsQuery;

/**
 * Lists the skills of a session through {@link SkillCatalog}.
 */
public class ListSkillsQueryService implements ListSkillsQuery {

  private final SkillCatalog skillCatalog;
  private final TurnApplicationMapper mapper;

  /**
   * Creates the query.
   *
   * @param skillCatalog skills of a session
   * @param mapper converts the skills
   */
  public ListSkillsQueryService(SkillCatalog skillCatalog, TurnApplicationMapper mapper) {
    this.skillCatalog = skillCatalog;
    this.mapper = mapper;
  }

  @Override
  public List<SkillSummaryResult> execute(ListSkillsCriteria criteria) {
    return mapper.toSkillSummaryResults(skillCatalog.visible(criteria.workingDirectory()));
  }
}
