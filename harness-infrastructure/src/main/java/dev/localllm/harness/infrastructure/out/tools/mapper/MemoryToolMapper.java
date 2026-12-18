package dev.localllm.harness.infrastructure.out.tools.mapper;

import java.nio.file.Path;
import java.util.Locale;

import org.jspecify.annotations.Nullable;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import dev.localllm.harness.application.dto.command.AddMemoryCommand;
import dev.localllm.harness.application.dto.command.DeleteMemoryCommand;
import dev.localllm.harness.application.model.MemoryScope;

/**
 * Builds the commands of {@code memory_save} and {@code memory_forget} from the tool arguments.
 */
@Mapper
public interface MemoryToolMapper {

  /**
   * Builds the command of {@code memory_save}.
   *
   * @param scope scope chosen by the model
   * @param workingDirectory working directory of the call
   * @param text the fact
   * @return add command
   */
  @Mapping(target = "scope", source = "scope")
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  @Mapping(target = "text", source = "text")
  AddMemoryCommand toAddMemoryCommand(MemoryScope scope, Path workingDirectory, String text);

  /**
   * Builds the command of {@code memory_forget}.
   *
   * @param reference full or short id given by the model
   * @return delete command
   */
  @Mapping(target = "reference", source = "reference")
  DeleteMemoryCommand toDeleteMemoryCommand(String reference);

  /**
   * Reads the scope argument; absent means global.
   *
   * @param scope {@code global}, {@code project} or {@code null}
   * @return scope
   * @throws IllegalArgumentException for any other value, so the model gets an error result
   */
  default MemoryScope toMemoryScope(@Nullable String scope) {
    if (scope == null || scope.isBlank()) {
      return MemoryScope.GLOBAL;
    }
    for (MemoryScope value : MemoryScope.values()) {
      if (value.name().equalsIgnoreCase(scope.strip())) {
        return value;
      }
    }
    throw new IllegalArgumentException(
        "scope must be global or project, not " + scope.toLowerCase(Locale.ROOT));
  }
}
