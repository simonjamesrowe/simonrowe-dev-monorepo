package com.simonrowe.brainwave;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads the words from a photo of a spelling book or sheet. The photo is never stored: it goes to
 * the model once and is dropped, and a grown-up confirms the words before a child sees them.
 */
@Component
public class WordSheetReader {

  static final int MAX_WORDS = 40;

  private static final String PROMPT = """
      This is a photo of a child's weekly spelling words: a page of a spelling book, often
      handwritten, or a printed sheet. It may be rotated, at an angle or in shadow.

      List the spelling words in the order they appear.
      - Only the words to be learnt. Leave out headings, dates, names, instructions, page numbers,
        marks, and any example sentences.
      - For each word, first give its letters exactly as they are on the page, one at a time with
        spaces between them, such as "w e n s d a y". Do this from the page, not from memory, and
        keep any mistake. Then give the word as text.
      - If the child has written a word out several times, list it once.
      - If you cannot read a word with confidence, still give your best reading and set unsure to
        true. Never invent a word that is not on the page.
      - If there are no spelling words, return an empty list.
      """;

  private static final String SCHEMA = """
      {"type":"object","additionalProperties":false,"required":["words"],
       "properties":{"words":{"type":"array","items":{"type":"object",
        "additionalProperties":false,"required":["letters","text","unsure"],
        "properties":{"letters":{"type":"string"},
         "text":{"type":"string"},"unsure":{"type":"boolean"}}}}}}
      """;

  private final BrainwaveModel model;
  private final WordBook book;

  public WordSheetReader(final BrainwaveModel model, final WordBook book) {
    this.model = model;
    this.book = book;
  }

  /**
   * A word read from the page.
   *
   * @param check whether the grown-up should look twice: hard to read, not in the
   *     dictionary, or not quite what is on the page
   */
  public record ReadWord(String text, boolean check) {
  }

  /**
   * Reads one photo. An empty list means there was nothing to read, or that most of it would be
   * guesswork: on a blurred page the model offers likely words that are not there.
   */
  public List<ReadWord> read(final byte[] photo) {
    final String answer = model.ask(PROMPT, null, photo, imageType(photo), SCHEMA);
    final JsonNode json;
    try {
      json = JsonMapper.shared().readTree(answer);
    } catch (JacksonException malformed) {
      throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
          "The photo could not be read. Try again.", malformed);
    }
    final List<ReadWord> words = new ArrayList<>();
    final Set<String> seen = new HashSet<>();
    int guesses = 0;
    for (final JsonNode node : json.path("words")) {
      final String text = node.path("text").asString("").strip();
      final String word = WordBook.normalise(text);
      if (words.size() < MAX_WORDS && WordBook.spellable(word) && seen.add(word)) {
        final boolean guess = node.path("unsure").asBoolean(true);
        guesses += guess ? 1 : 0;
        // A mistake copied into the book tends to be put right without a word said. The letters
        // give it away, and the grown-up is asked.
        final boolean changed = !lettersOf(node.path("letters").asString("")).equals(
            lettersOf(word));
        words.add(new ReadWord(text, guess || changed || !book.known(word)));
      }
    }
    return guesses * 2 > words.size() ? List.of() : words;
  }

  private static String lettersOf(final String text) {
    return text.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
  }

  /** The type from the file's own first bytes, never from what the browser said it was. */
  static String imageType(final byte[] bytes) {
    if (bytes.length > 3 && (bytes[0] & 0xff) == 0xff && (bytes[1] & 0xff) == 0xd8) {
      return "image/jpeg";
    }
    if (bytes.length > 8 && (bytes[0] & 0xff) == 0x89 && bytes[1] == 'P' && bytes[2] == 'N') {
      return "image/png";
    }
    if (bytes.length > 12 && bytes[0] == 'R' && bytes[1] == 'I' && bytes[8] == 'W'
        && bytes[9] == 'E') {
      return "image/webp";
    }
    throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
        "Use a JPEG, PNG or WebP photo");
  }
}
