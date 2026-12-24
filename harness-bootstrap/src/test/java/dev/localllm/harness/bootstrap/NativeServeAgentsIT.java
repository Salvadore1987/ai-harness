package dev.localllm.harness.bootstrap;

import java.util.List;

import org.junit.jupiter.api.Tag;

/**
 * {@link ServeAgentsIT} with the native executable, started like {@link NativeImageSmokeIT}.
 */
@Tag("native")
class NativeServeAgentsIT extends ServeAgentsIT {

  @Override
  List<String> harness() {
    return List.of(System.getProperty("harness.native.binary", ""));
  }
}
