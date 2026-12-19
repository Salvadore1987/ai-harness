package dev.localllm.harness.adapter.openai.mapper;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.openai.core.JsonNumber;
import com.openai.core.JsonValue;
import com.openai.models.models.Model;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import dev.localllm.harness.application.model.ModelCapability;
import dev.localllm.harness.application.model.ModelInfo;

/**
 * Converts the models of an OpenAI-compatible API into the core model description.
 *
 * <p>The protocol does not report capabilities: every model is offered tools, and thinking is
 * known only for the models the provider configuration marks as reasoning. Neither does it
 * standardize the context window; the fields some APIs add are read in their order.
 */
@Mapper
public interface ModelInfoOpenAiMapper {

  /** Placeholder for metadata a hosted model does not have. */
  String NOT_APPLICABLE = "-";

  /** Fields of a model that carry its context window, as some APIs name them. */
  List<String> CONTEXT_FIELDS = List.of("context_length", "context_window", "max_input_tokens");

  /**
   * Converts one model.
   *
   * @param name model id
   * @param reasoning whether the model reasons before answering
   * @return model description
   */
  @Mapping(target = "name", source = "name")
  @Mapping(target = "parameterSize", constant = NOT_APPLICABLE)
  @Mapping(target = "quantization", constant = NOT_APPLICABLE)
  @Mapping(target = "capabilities", expression = "java(toCapabilities(reasoning))")
  ModelInfo toModelInfo(String name, boolean reasoning);

  /**
   * Capabilities of a model.
   *
   * @param reasoning whether the model reasons before answering
   * @return {@code TOOLS}, plus {@code THINKING} for a reasoning model
   */
  default Set<ModelCapability> toCapabilities(boolean reasoning) {
    Set<ModelCapability> capabilities = EnumSet.of(ModelCapability.TOOLS);
    if (reasoning) {
      capabilities.add(ModelCapability.THINKING);
    }
    return capabilities;
  }

  /**
   * Reads the context window an API reports for a model, if it does.
   *
   * @param model model returned by {@code GET /models}
   * @return context window in tokens; empty if no known field holds a positive number
   */
  default Optional<Integer> toContextLength(Model model) {
    Map<String, JsonValue> properties = model._allProperties();
    for (String field : CONTEXT_FIELDS) {
      if (properties.get(field) instanceof JsonNumber number
          && number.value().longValue() > 0) {
        return Optional.of((int) Math.min(number.value().longValue(), Integer.MAX_VALUE));
      }
    }
    return Optional.empty();
  }
}
