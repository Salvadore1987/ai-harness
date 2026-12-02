package dev.localllm.harness.adapter.anthropic.mapper;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

import com.anthropic.models.models.ModelCapabilities;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import dev.localllm.harness.application.model.ModelCapability;
import dev.localllm.harness.application.model.ModelInfo;

/**
 * Converts a model of the Claude Models API into the core model description.
 *
 * <p>Claude models have no published parameter count or quantization. Every Claude model calls
 * tools; thinking is taken from the reported capabilities.
 */
@Mapper
public interface ModelInfoAnthropicMapper {

  /** Placeholder for metadata a hosted model does not have. */
  String NOT_APPLICABLE = "-";

  /**
   * Converts one model.
   *
   * @param model model returned by the Models API
   * @return model description
   */
  @Mapping(target = "name", expression = "java(model.id())")
  @Mapping(target = "parameterSize", constant = NOT_APPLICABLE)
  @Mapping(target = "quantization", constant = NOT_APPLICABLE)
  @Mapping(target = "capabilities", expression = "java(toCapabilities(model.capabilities()))")
  ModelInfo toModelInfo(com.anthropic.models.models.ModelInfo model);

  /**
   * Keeps the capabilities the harness cares about.
   *
   * @param capabilities capabilities reported by the API, empty for an older API answer
   * @return {@code TOOLS}, plus {@code THINKING} if the model supports it
   */
  default Set<ModelCapability> toCapabilities(Optional<ModelCapabilities> capabilities) {
    Set<ModelCapability> result = EnumSet.of(ModelCapability.TOOLS);
    boolean thinking = capabilities
        .flatMap(reported -> reported._thinking().asKnown())
        .flatMap(reported -> reported._supported().asKnown())
        .orElse(false);
    if (thinking) {
      result.add(ModelCapability.THINKING);
    }
    return result;
  }
}
