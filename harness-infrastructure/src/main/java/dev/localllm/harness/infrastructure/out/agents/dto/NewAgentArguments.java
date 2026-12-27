package dev.localllm.harness.infrastructure.out.agents.dto;

import java.util.List;

import org.jspecify.annotations.Nullable;
import org.springframework.ai.tool.annotation.ToolParam;

/**
 * Agent the model describes in {@code agent_create}: the fields of an agent file and the role. A
 * model may leave out also what the schema requires.
 *
 * @param name agent name
 * @param description when to use the agent
 * @param provider provider id
 * @param model model of the provider
 * @param systemPrompt the role, body of the file
 * @param thinking whether the model thinks before it answers
 * @param skills names of the skills
 * @param permissionMode value of the field in the file
 * @param memory value of the field in the file
 * @param scope scope of the call: models also put it here instead of next to the definition
 */
public record NewAgentArguments(
    @ToolParam(description = "Lower-case Latin letters, digits and hyphens, for example "
        + "java-reviewer") @Nullable String name,
    @ToolParam(description = "When to call the agent, one or two sentences")
    @Nullable String description,
    @ToolParam(description = "Id of a configured provider. If you do not know it, pass an empty "
        + "string: the error lists the providers with their default models")
    @Nullable String provider,
    @ToolParam(description = "Model of that provider") @Nullable String model,
    @ToolParam(description = "The role of the agent: its complete system prompt")
    @Nullable String systemPrompt,
    @ToolParam(required = false, description = "Whether the model thinks before it answers; "
        + "false by default") @Nullable Boolean thinking,
    @ToolParam(required = false, description = "Names of existing skills whose text the agent "
        + "always gets") @Nullable List<@Nullable String> skills,
    @ToolParam(required = false, description = "plan (only reads), default (asks before "
        + "changes), acceptEdits or auto; leave out to work in the mode of the chat")
    @Nullable String permissionMode,
    @ToolParam(required = false, description = "Own long-term memory of the agent: user (for "
        + "all projects) or project; leave out for none") @Nullable String memory,
    @ToolParam(required = false, description = "Same as scope of the call; leave out if it is "
        + "given there") @Nullable String scope) {
}
