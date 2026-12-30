package com.simonrowe.brainwave;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One spelling pattern from the National Curriculum's appendix 1.
 *
 * @param regex matches a whole word; its first group that took part is the letters to underline
 * @param prefix whether the letters are a prefix, so what follows must be a word by itself
 */
public record SpellingPattern(String key, String years, String label, String regex,
    boolean prefix) {

  /** The letters this pattern is about, if the word has it. */
  @JsonIgnore
  Optional<String> lettersIn(final String word) {
    final Matcher matcher = Pattern.compile(regex).matcher(word);
    if (!matcher.matches()) {
      return Optional.empty();
    }
    for (int group = 1; group <= matcher.groupCount(); group++) {
      if (matcher.group(group) != null) {
        return Optional.of(matcher.group(group));
      }
    }
    return Optional.of(word);
  }
}
