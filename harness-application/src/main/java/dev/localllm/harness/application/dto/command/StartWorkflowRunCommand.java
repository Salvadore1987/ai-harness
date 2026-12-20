package dev.localllm.harness.application.dto.command;

import java.nio.file.Path;

/**
 * Prepares a run of a workflow.
 *
 * @param name workflow name; a project workflow hides the global one
 * @param workingDirectory directory the agents work in
 * @param input task of the run
 */
public record StartWorkflowRunCommand(String name, Path workingDirectory, String input) {
}
