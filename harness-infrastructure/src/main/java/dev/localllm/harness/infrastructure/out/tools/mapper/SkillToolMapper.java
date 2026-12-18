package dev.localllm.harness.infrastructure.out.tools.mapper;

import java.nio.file.Path;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import dev.localllm.harness.application.dto.query.LoadSkillCriteria;

/**
 * Builds the criteria of the {@code skill} tool.
 */
@Mapper
public interface SkillToolMapper {

  /**
   * Builds the criteria of {@code skill}.
   *
   * @param workingDirectory working directory of the call
   * @param name skill name given by the model
   * @return criteria
   */
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  @Mapping(target = "name", source = "name")
  LoadSkillCriteria toLoadSkillCriteria(Path workingDirectory, String name);
}
