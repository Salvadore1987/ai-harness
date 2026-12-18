package dev.localllm.harness.infrastructure.out.tools;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.dto.result.SkillContentResult;
import dev.localllm.harness.application.port.in.LoadSkillQuery;
import dev.localllm.harness.infrastructure.out.tools.mapper.SkillToolMapper;

/**
 * The {@code skill} tool: gives the model the instructions of a skill listed in the system
 * prompt. It only reads the {@code SKILL.md}; other files of the folder are listed, the model
 * reads them with {@code read_file} where it has file tools.
 */
@Component
public class SkillTools {

  private final LoadSkillQuery loadSkillQuery;
  private final SkillToolMapper mapper;

  /**
   * Creates the tool.
   *
   * @param loadSkillQuery loads a skill of the session
   * @param mapper builds the criteria from the tool arguments
   */
  public SkillTools(LoadSkillQuery loadSkillQuery, SkillToolMapper mapper) {
    this.loadSkillQuery = loadSkillQuery;
    this.mapper = mapper;
  }

  /**
   * Loads a skill.
   *
   * @param name name of the skill from the Skills section
   * @param context tool context with the working directory
   * @return instructions, folder and files of the skill
   */
  @Tool(name = LoadSkillQuery.TOOL_NAME, resultConverter = PlainTextResultConverter.class,
      description = """
      Load the instructions of a skill listed in the Skills section of the system prompt. \
      Call it when the request matches the description of the skill, then follow the \
      instructions.""")
  public String skill(
      @ToolParam(description = "Name of the skill, for example commit-message") String name,
      ToolContext context) {
    SkillContentResult skill = loadSkillQuery.execute(
        mapper.toLoadSkillCriteria(ToolContexts.workingDirectory(context), name));
    StringBuilder text = new StringBuilder()
        .append("Skill ").append(skill.name()).append(", folder ").append(skill.path())
        .append("\n\n").append(skill.body());
    if (!skill.files().isEmpty()) {
      text.append("\n\nOther files of the skill folder:");
      skill.files().forEach(file -> text.append("\n- ").append(file));
    }
    return text.toString();
  }
}
