package dev.localllm.harness.application.service;

import dev.localllm.harness.application.dto.query.ExpandSkillCriteria;
import dev.localllm.harness.application.dto.result.ExpandedSkillResult;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.Skill;
import dev.localllm.harness.application.port.in.ExpandSkillQuery;

/**
 * Builds the message of a skill call: the call as the user typed it, so the history and the
 * session title show it, then the instructions of the skill.
 */
public class ExpandSkillQueryService implements ExpandSkillQuery {

  private final SkillCatalog skillCatalog;
  private final TurnApplicationMapper mapper;

  /**
   * Creates the query.
   *
   * @param skillCatalog skills of a session
   * @param mapper builds the result
   */
  public ExpandSkillQueryService(SkillCatalog skillCatalog, TurnApplicationMapper mapper) {
    this.skillCatalog = skillCatalog;
    this.mapper = mapper;
  }

  @Override
  public ExpandedSkillResult execute(ExpandSkillCriteria criteria) {
    Skill skill = skillCatalog.load(criteria.workingDirectory(), criteria.name());
    String name = skill.descriptor().name();
    String arguments = criteria.arguments().strip();
    String call = arguments.isEmpty() ? "/" + name : "/" + name + " " + arguments;
    return mapper.toExpandedSkillResult(call + "\n\nFollow the skill \"" + name
        + "\" for the request above. Its folder: " + skill.descriptor().directory()
        + "\n\n" + skill.body().strip());
  }
}
