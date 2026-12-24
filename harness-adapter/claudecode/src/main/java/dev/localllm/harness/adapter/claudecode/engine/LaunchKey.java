package dev.localllm.harness.adapter.claudecode.engine;

import java.nio.file.Path;
import java.util.Set;

import dev.localllm.harness.application.model.PromptMode;
import dev.localllm.harness.application.model.ToolSpec;

/**
 * What a running process was started with; a turn that needs anything else gets a new process
 * that resumes the session. Claude Code reads the system prompt and lists the tools only at the
 * start.
 *
 * @param model model of the process
 * @param mode mode of the process
 * @param workingDirectory directory of the process
 * @param systemPrompt system prompt of the process
 * @param tools tools the MCP server lists; the description of {@code agent_run} names the agents
 */
record LaunchKey(
    String model,
    PromptMode mode,
    Path workingDirectory,
    String systemPrompt,
    Set<ToolSpec> tools) {
}
