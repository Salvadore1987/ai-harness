package dev.localllm.harness.infrastructure.in.cli;

import java.util.Locale;

import picocli.CommandLine.ITypeConverter;
import picocli.CommandLine.TypeConversionException;

import dev.localllm.harness.application.model.KnowledgeExportFormat;

/**
 * Reads the export format of a collection in any letter case.
 */
public final class KnowledgeExportFormatConverter implements ITypeConverter<KnowledgeExportFormat> {

  @Override
  public KnowledgeExportFormat convert(String value) {
    try {
      return KnowledgeExportFormat.valueOf(value.toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException e) {
      throw new TypeConversionException("expected bundle or jsonl but was '" + value + "'");
    }
  }
}
