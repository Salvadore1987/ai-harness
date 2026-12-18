package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.query.ExpandSkillCriteria;
import dev.localllm.harness.application.dto.result.ExpandedSkillResult;
import dev.localllm.harness.application.exception.SkillNotFoundException;

/**
 * Turns {@code /<name> [arguments]} into the user message of a turn.
 */
public interface ExpandSkillQuery {

  /**
   * Builds the message: the call, then the instructions of the skill.
   *
   * @param criteria directory of the session, skill name and arguments
   * @return the message
   * @throws SkillNotFoundException if the session sees no skill with this name
   */
  ExpandedSkillResult execute(ExpandSkillCriteria criteria);
}
