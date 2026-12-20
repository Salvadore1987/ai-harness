package dev.localllm.harness.adapter.claudecode.protocol;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

class StreamJsonWriterTest {

  @Test
  void mcpConfig_HarnessServer_WaitsAnHourForATool() {
    // Arrange
    StreamJsonWriter writer = new StreamJsonWriter();

    // Act
    String config = writer.mcpConfig("harness", "http://127.0.0.1:1/mcp", "token");

    // Assert
    JsonNode server = JsonMapper.shared().readTree(config).at("/mcpServers/harness");
    assertThat(server.get("timeout").asLong()).isEqualTo(3_600_000);
    assertThat(server.at("/headers/Authorization").asString()).isEqualTo("Bearer token");
  }
}
