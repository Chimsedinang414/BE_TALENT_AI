package com.searchjob.jobpostingservice.infrastructure.search;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** Fold both indexed text and queries, including Vietnamese đ, without an ES plugin. */
public final class JobSearchText {
  private static final Pattern MARKS = Pattern.compile("\\p{M}+");
  private static final Pattern LITERAL_SYMBOLS = Pattern.compile("[+#%*?\\\\]");

  private JobSearchText() {}

  public static String fold(String value) {
    if (value == null) return null;
    return MARKS.matcher(Normalizer.normalize(value, Normalizer.Form.NFD))
        .replaceAll("")
        .toLowerCase(Locale.ROOT)
        .replace('đ', 'd');
  }

  public static Map<String, Object> keyword(String value) {
    var alternatives = new ArrayList<Object>();
    alternatives.add(ProjectionClient.contains("title", value));
    alternatives.add(ProjectionClient.contains("description", value));
    alternatives.add(ProjectionClient.term("searchSkills.raw", fold(value.strip())));
    // Standard tokenization drops these symbols: keep C++/C#/literal wildcard queries exact.
    if (!LITERAL_SYMBOLS.matcher(value).find())
      alternatives.add(
          Map.of(
              "multi_match",
              Map.of(
                  "query", fold(value.strip()),
                  "fields", List.of("searchTitle", "searchDescription", "searchSkills"),
                  "type", "best_fields",
                  "operator", "and",
                  "fuzziness", "AUTO",
                  "prefix_length", 0,
                  "max_expansions", 25)));
    return Map.of("bool", Map.of("should", alternatives, "minimum_should_match", 1));
  }
}
