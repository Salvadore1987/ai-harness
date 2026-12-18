package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.query.LoadSkillCriteria;
import dev.localllm.harness.application.dto.result.SkillContentResult;
import dev.localllm.harness.application.exception.SkillNotFoundException;

/**
 * Loads the instructions of a skill for the model.
 */
public interface LoadSkillQuery {

  /** Name of the tool that runs this query. */
  String TOOL_NAME = "skill";

  /**
   * Loads the skill.
   *
   * @param criteria directory of the session and skill name
   * @return instructions, folder and files of the skill
   * @throws SkillNotFoundException if the session sees no skill with this name
   */
  SkillContentResult execute(LoadSkillCriteria criteria);
}
