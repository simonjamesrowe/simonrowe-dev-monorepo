package com.simonrowe.brainwave;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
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
      - Copy each word as it is written, even if you think it is spelt wrongly. Never correct one.
      - If the child has written a word out several times, list it once.
      - If you cannot read a word with confidence, still give your best reading and set unsure to
        true. Never invent a word that is not on the page.
      - If there are no spelling words, return an empty list.
      """;

  private static final String SCHEMA = """
      {"type":"object","additionalProperties":false,"required":["words"],
       "properties":{"words":{"type":"array","items":{"type":"object",
        "additionalProperties":false,"required":["text","unsure"],
        "properties":{"text":{"type":"string"},"unsure":{"type":"boolean"}}}}}}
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
   * @param check whether the grown-up should look twice: hard to read, or not in the dictionary
   */
  public record ReadWord(String text, boolean check) {
  }

  /** Reads one photo. */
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
    for (final JsonNode node : json.path("words")) {
      final String text = node.path("text").asString("").strip();
      final String word = WordBook.normalise(text);
      if (words.size() < MAX_WORDS && WordBook.spellable(word) && seen.add(word)) {
        words.add(new ReadWord(text, node.path("unsure").asBoolean(true) || !book.known(word)));
      }
    }
    return words;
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
