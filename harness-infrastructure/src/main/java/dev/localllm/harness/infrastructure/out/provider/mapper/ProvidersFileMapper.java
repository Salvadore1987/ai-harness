package dev.localllm.harness.infrastructure.out.provider.mapper;

import java.net.URI;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderSettings;
import dev.localllm.harness.infrastructure.out.provider.dto.StoredProvider;

/**
 * Converts the settings of stored providers to the entries of {@code providers.json} and back.
 */
@Mapper(imports = {List.class, Map.class})
public interface ProvidersFileMapper {

  /**
   * Builds the entry of a provider.
   *
   * @param settings stored provider
   * @return its entry
   */
  @Mapping(target = "id", source = "provider")
  StoredProvider toStored(ProviderSettings settings);

  /**
   * Restores a provider from its entry; missing models, headers and options read as none.
   *
   * @param stored the entry
   * @return the settings
   * @throws IllegalArgumentException if a value is invalid, such as an id that is not a slug
   * @throws NullPointerException if a required value is missing
   */
  @Mapping(target = "provider", source = "id")
  @Mapping(target = "models", source = "models", defaultExpression = "java(List.of())")
  @Mapping(target = "headers", source = "headers", defaultExpression = "java(Map.of())")
  @Mapping(target = "options", source = "options", defaultExpression = "java(Map.of())")
  ProviderSettings toSettings(StoredProvider stored);

  /**
   * Writes an id.
   *
   * @param provider id
   * @return its slug
   */
  default String toText(ProviderId provider) {
    return provider.value();
  }

  /**
   * Reads an id.
   *
   * @param value slug
   * @return id
   */
  default ProviderId toProviderId(String value) {
    return new ProviderId(value);
  }

  /**
   * Writes an address.
   *
   * @param uri address, {@code null} if not set
   * @return its text, or {@code null}
   */
  default @Nullable String toText(@Nullable URI uri) {
    return uri == null ? null : uri.toString();
  }

  /**
   * Reads an address.
   *
   * @param value address text, {@code null} if not set
   * @return address, or {@code null}
   */
  default @Nullable URI toUri(@Nullable String value) {
    return value == null ? null : URI.create(value);
  }
}
