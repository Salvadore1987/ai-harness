package dev.localllm.harness.application.service;

import dev.localllm.harness.application.dto.query.LoadSkillCriteria;
import dev.localllm.harness.application.dto.result.SkillContentResult;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.port.in.LoadSkillQuery;

/**
 * Loads a skill of a session through {@link SkillCatalog}.
 */
public class LoadSkillQueryService implements LoadSkillQuery {

  private final SkillCatalog skillCatalog;
  private final TurnApplicationMapper mapper;

  /**
   * Creates the query.
   *
   * @param skillCatalog skills of a session
   * @param mapper converts the skill
   */
  public LoadSkillQueryService(SkillCatalog skillCatalog, TurnApplicationMapper mapper) {
    this.skillCatalog = skillCatalog;
    this.mapper = mapper;
  }

  @Override
  public SkillContentResult execute(LoadSkillCriteria criteria) {
    return mapper.toSkillContentResult(
        skillCatalog.load(criteria.workingDirectory(), criteria.name()));
  }
}
