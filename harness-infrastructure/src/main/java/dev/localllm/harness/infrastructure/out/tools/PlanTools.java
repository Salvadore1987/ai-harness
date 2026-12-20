package dev.localllm.harness.infrastructure.out.tools;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.out.ApprovalPort;

/**
 * {@code present_plan}: the model asks the user to approve its plan. The question is asked
 * before the call runs, so the tool runs only for an approved plan and tells the model to go on.
 */
@Component
public class PlanTools {

  /**
   * Accepts an approved plan.
   *
   * @param plan the plan
   * @return what to do next, for the model
   */
  @Tool(name = ApprovalPort.PRESENT_PLAN_TOOL,
      resultConverter = PlainTextResultConverter.class,
      description = """
      Show the user your plan and wait until they approve it or ask to change it. Call it in \
      plan mode when you have studied the project and the plan is complete; it is the only way \
      to leave plan mode.""")
  public String presentPlan(
      @ToolParam(description = "The complete plan in Markdown, in the language of the user: the "
          + "goal, the steps with the files to change, and how to check the result") String plan) {
    if (plan.isBlank()) {
      throw new IllegalArgumentException("The plan is empty");
    }
    return "The user approved the plan, plan mode is over. Carry out the plan now with the "
        + "tools, step by step.";
  }
}
