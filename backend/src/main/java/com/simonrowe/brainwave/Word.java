package com.simonrowe.brainwave;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * A word to spell, shared by everyone. It holds nothing about any child.
 *
 * @param id the word in lower case
 * @param text the word as it is written, such as {@code February}
 * @param band the curriculum years it belongs to, or null for a school word outside both lists
 * @param pattern the spelling pattern it practises, which is the objective an answer records
 * @param position its place in the statutory list, or 0
 * @param level how common it is: 10 is everyday, 50 is rare
 * @param tricky the letters people get wrong, underlined on the sticker
 * @param sentence a sentence holding the word exactly once
 * @param clip its recording, or null until one is made
 * @param problem what is wrong with its recording or sentence, or null
 * @param failures how many times making its sentence or recording has failed
 */
@Document(Word.COLLECTION)
public record Word(@Id String id, String text, Source source, String band, String pattern,
    int position, int level, String tricky, String sentence, Clip clip, String problem,
    int failures, Instant createdAt) {

  public static final String COLLECTION = "words";

  /** Set when a child reports a recording. The word is then shown instead, unless it is extra. */
  static final String SOUNDED_WRONG = "A child said this sounded wrong.";
  static final String NO_VOICE = "Shown on screen instead of spoken.";

  /** Where a word came from. {@code LEFT_OUT} remembers a word judged unsuitable as an extra. */
  public enum Source {
    STATUTORY, SCHOOL, EXTRA, LEFT_OUT
  }

  /**
   * A recording of "word. sentence. word." in one file.
   *
   * @param file its name in the media store
   * @param wordStartMs where the last part, the word on its own, starts
   */
  public record Clip(String file, int wordStartMs, int durationMs, Instant madeAt) {
  }

  /**
   * Whether a child may be given it. An extra word with something wrong is left out; a school or
   * statutory word is not, because the child is tested on it whatever we think.
   */
  public boolean playable() {
    return source == Source.EXTRA ? clip != null && problem == null : source != Source.LEFT_OUT;
  }

  /** Whether to say it. If not, the child sees it, covers it and writes it. */
  public boolean spoken() {
    return clip != null && sentence != null
        && !SOUNDED_WRONG.equals(problem) && !NO_VOICE.equals(problem);
  }
}
