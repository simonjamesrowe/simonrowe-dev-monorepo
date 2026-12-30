package com.simonrowe.brainwave;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads the words from a photo of a spelling book or sheet. The photo is never stored: it goes to
 * the model and is dropped.
 *
 * <p>Nobody has to check the words first, so the photo is read twice, separately. A word that both
 * readings found, and that is a real word, can go straight to the child. Only the rest are asked
 * about.
 */
@Component
public class WordSheetReader {

  static final int MAX_WORDS = 40;
  private static final Executor READERS = Executors.newVirtualThreadPerTaskExecutor();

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
   * @param check whether to ask a grown-up about it: only one reading found it, neither was
   *     sure of it, or it is not in the dictionary
   */
  public record ReadWord(String text, boolean check) {
  }

  /**
   * A word in one reading. {@code sure} is false for a guess, or when the letters spell another.
   */
  private record Reading(String text, boolean sure) {
  }

  /**
   * Reads one photo. An empty list means there was nothing to read, or that most of it would be
   * guesswork: on a blurred page the model offers likely words that are not there.
   */
  public List<ReadWord> read(final byte[] photo) {
    final String type = imageType(photo);
    // At the same time, so that a scan takes no longer than one reading.
    final CompletableFuture<Map<String, Reading>> other = CompletableFuture
        .supplyAsync(() -> readOnce(photo, type), READERS)
        // Without a second opinion every word is asked about, which is better than none at all.
        .exceptionally(failed -> Map.of());
    final Map<String, Reading> first;
    try {
      first = readOnce(photo, type);
    } catch (RuntimeException failed) {
      final Map<String, Reading> only = other.join();
      if (only.isEmpty()) {
        throw failed;
      }
      return together(only, Map.of());
    }
    return together(first, other.join());
  }

  private List<ReadWord> together(final Map<String, Reading> first,
      final Map<String, Reading> second) {
    final Map<String, Reading> all = new LinkedHashMap<>(first);
    second.forEach(all::putIfAbsent);
    return all.entrySet().stream().limit(MAX_WORDS).map(found -> {
      final String word = found.getKey();
      final boolean agreed = first.containsKey(word) && second.containsKey(word);
      final boolean sure = agreed && (first.get(word).sure() || second.get(word).sure());
      return new ReadWord(found.getValue().text(), !sure || !book.known(word));
    }).toList();
  }

  /** One reading of the photo, by the word in lower case, or empty when it was mostly guesses. */
  private Map<String, Reading> readOnce(final byte[] photo, final String type) {
    final String answer = model.ask(PROMPT, null, photo, type, SCHEMA);
    final JsonNode json;
    try {
      json = JsonMapper.shared().readTree(answer);
    } catch (JacksonException malformed) {
      throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
          "The photo could not be read. Try again.", malformed);
    }
    final Map<String, Reading> words = new LinkedHashMap<>();
    int guesses = 0;
    for (final JsonNode node : json.path("words")) {
      final String text = node.path("text").asString("").strip();
      final String word = WordBook.normalise(text);
      if (words.size() < MAX_WORDS && WordBook.spellable(word) && !words.containsKey(word)) {
        final boolean guess = node.path("unsure").asBoolean(true);
        guesses += guess ? 1 : 0;
        // A mistake copied into the book tends to be put right without a word said, and the right
        // spelling is the one to learn. But "desert" put right to "dessert" may be a wrong turn.
        final String letters = lettersOf(node.path("letters").asString(""));
        final boolean another = !letters.equals(lettersOf(word)) && book.known(letters);
        words.put(word, new Reading(text, !guess && !another));
      }
    }
    return guesses * 2 > words.size() ? Map.of() : words;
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
