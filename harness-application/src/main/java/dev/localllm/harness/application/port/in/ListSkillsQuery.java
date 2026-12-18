package dev.localllm.harness.application.port.in;

import java.util.List;

import dev.localllm.harness.application.dto.query.ListSkillsCriteria;
import dev.localllm.harness.application.dto.result.SkillSummaryResult;

/**
 * Lists the skills a session sees.
 */
public interface ListSkillsQuery {

  /**
   * Lists the skills.
   *
   * @param criteria directory of the session
   * @return skills sorted by name
   */
  List<SkillSummaryResult> execute(ListSkillsCriteria criteria);
}
