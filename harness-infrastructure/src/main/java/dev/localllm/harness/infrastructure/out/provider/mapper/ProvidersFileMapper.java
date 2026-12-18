package dev.localllm.harness.infrastructure.out.provider.mapper;

import java.net.URI;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import dev.localllm.harness.application.model.ProviderDefinition;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.infrastructure.out.provider.dto.StoredProvider;

/**
 * Converts provider configurations to the entries of {@code providers.json} and back.
 */
@Mapper
public interface ProvidersFileMapper {

  /**
   * Builds the entry of a provider.
   *
   * @param definition stored provider
   * @return its entry
   */
  @Mapping(target = "id", source = "provider")
  StoredProvider toStored(ProviderDefinition definition);

  /**
   * Restores a provider from its entry.
   *
   * @param stored the entry
   * @return the provider, with source {@code STORED}
   * @throws IllegalArgumentException if a value is invalid, such as an id that is not a slug
   * @throws NullPointerException if a required value is missing
   */
  @Mapping(target = "provider", source = "id")
  @Mapping(target = "source", constant = "STORED")
  ProviderDefinition toDefinition(StoredProvider stored);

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
   * @param uri address
   * @return its text
   */
  default String toText(URI uri) {
    return uri.toString();
  }

  /**
   * Reads an address.
   *
   * @param value address text
   * @return address
   */
  default URI toUri(String value) {
    return URI.create(value);
  }
}
