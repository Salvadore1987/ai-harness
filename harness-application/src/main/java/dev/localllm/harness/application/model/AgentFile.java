package dev.localllm.harness.application.model;

import java.nio.file.Path;

/**
 * An agent file as it is going to be written.
 *
 * @param file absolute path of the file
 * @param text its complete text
 */
public record AgentFile(Path file, String text) {
}
