package com.simonrowe.brainwave;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Asks a model for a sentence for each word, and checks every answer in code. */
@Component
public class WordWriter {

  /** Most words in one call. */
  static final int BATCH = 50;
  private static final int SHORTEST = 12;
  private static final int LONGEST = 110;
  private static final Pattern PLAIN = Pattern.compile("[A-Z][A-Za-z ,'-]++[.?!]");

  private static final String PROMPT = """
      You write the example sentences for a spelling game played by children aged 7 to 11 in
      England. Each sentence is read aloud after its word, and the child then spells the word.

      For every word you are given, return exactly one entry:
      - sentence: one short, natural British English sentence of 5 to 14 words that a child would
        enjoy and that makes the word's meaning clear. Use the word exactly as given, once, and no
        other form of it. Plain words, letters, commas, apostrophes and one full stop, question
        mark or exclamation mark at the end. No names of real people, brands or places of worship.
      - suitable: false if the word is rude, frightening, about violence, drugs, alcohol, sex or
        death, a brand, mostly American, unkind about somebody, slang, or short for a longer
        word. Also false unless a teacher in England could well set it as a spelling: be strict
        with rare words and with odd forms of ordinary ones. "crumb", "wrapper" and
        "psychologist" are suitable. "jamb", "gnus", "wryer" and "pseudo" are not.
      - fits: false if the word does not really show the spelling pattern named, if one is named.
        "uncle" does not show the prefix un-.
      - ambiguous: true if the word can be said in two ways ("minute", "wind", "record"). A
        word that only sounds like another one ("weight", "know") is not: the sentence tells
        them apart.
      """;

  private static final String SCHEMA = """
      {"type":"object","additionalProperties":false,"required":["words"],
       "properties":{"words":{"type":"array","items":{"type":"object",
        "additionalProperties":false,
        "required":["word","sentence","suitable","fits","ambiguous"],
        "properties":{
         "word":{"type":"string"},
         "sentence":{"type":"string"},
         "suitable":{"type":"boolean"},
         "fits":{"type":"boolean"},
         "ambiguous":{"type":"boolean"}}}}}}
      """;

  private final BrainwaveModel model;
  private final WordBook book;

  public WordWriter(final BrainwaveModel model, final WordBook book) {
    this.model = model;
    this.book = book;
  }

  /**
   * The model's answer about one word.
   *
   * @param sentence a checked sentence, or null when what came back could not be used
   */
  record Written(String sentence, boolean suitable, boolean fits, boolean ambiguous) {
  }

  /** Writes for up to {@link #BATCH} words. A word the model left out is missing from the map. */
  Map<String, Written> write(final List<String> words, final String patternLabel) {
    if (words.size() > BATCH) {
      throw new IllegalArgumentException("At most " + BATCH + " words a call");
    }
    final String request = "Spelling pattern: %s%nWords:%n%s"
        .formatted(patternLabel == null ? "none" : patternLabel, String.join("\n", words));
    final JsonNode answer;
    try {
      answer = JsonMapper.shared().readTree(model.ask(PROMPT, request, null, null, SCHEMA));
    } catch (JacksonException malformed) {
      return Map.of();
    }
    final Map<String, Written> written = new HashMap<>();
    for (final JsonNode node : answer.path("words")) {
      final String word = WordBook.normalise(node.path("word").asString(""));
      if (words.stream().anyMatch(asked -> WordBook.normalise(asked).equals(word))) {
        final String sentence = node.path("sentence").asString("").replace('’', '\'').strip();
        written.put(word, new Written(usable(word, sentence) ? sentence : null,
            node.path("suitable").asBoolean(false), node.path("fits").asBoolean(false),
            node.path("ambiguous").asBoolean(true)));
      }
    }
    return written;
  }

  /** Whether a sentence is safe to speak and to show with the word taken out. */
  boolean usable(final String word, final String sentence) {
    return sentence.length() >= SHORTEST && sentence.length() <= LONGEST
        && PLAIN.matcher(sentence).matches() && !book.blocked(sentence)
        && occurrences(word, sentence) == 1;
  }

  static int occurrences(final String word, final String sentence) {
    return (int) wholeWord(word).matcher(WordBook.normalise(sentence)).results().count();
  }

  /** The sentence with a gap where the word was. */
  static String gapped(final String word, final String sentence) {
    return wholeWord(word).matcher(sentence).replaceFirst("_____");
  }

  private static Pattern wholeWord(final String word) {
    return Pattern.compile("(?<![A-Za-z])" + Pattern.quote(word) + "(?![A-Za-z])",
        Pattern.CASE_INSENSITIVE);
  }
}
