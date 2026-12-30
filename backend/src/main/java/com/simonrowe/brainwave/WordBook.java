package com.simonrowe.brainwave;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * The words and patterns that ship with the app: the two statutory lists, a British dictionary
 * graded by how common each word is, the curriculum's spelling patterns, and words never to use.
 */
@Component
public class WordBook {

  static final String LOWER = "3-4";
  static final String UPPER = "5-6";
  /** Letters, with single hyphens, apostrophes or spaces between them. Bounded, so no backtrack. */
  private static final Pattern SPELLABLE = Pattern.compile("[a-z]++(?:[ '-][a-z]++){0,3}+");
  static final int MAX_WORD = 30;
  /** The rarest word ever offered, on the dictionary's own scale. */
  private static final int RAREST = 50;

  /** A statutory word with the sentence and tricky letters written for it. */
  public record ListedWord(String text, String tricky, String sentence, String band,
      int position) {
  }

  /** A dictionary word that has a pattern. */
  public record Candidate(String word, String tricky, int level) {
  }

  private final List<ListedWord> statutory;
  private final Map<String, Integer> dictionary;
  private final List<SpellingPattern> patterns;
  private final Set<String> blockedWords = new HashSet<>();
  private final List<String> blockedStems = new ArrayList<>();
  /** What extra words are chosen from. Checked against the blocked list once, not every time. */
  private final List<Map.Entry<String, Integer>> offered;

  public WordBook() {
    final List<ListedWord> listed = new ArrayList<>(list(LOWER));
    listed.addAll(list(UPPER));
    statutory = List.copyOf(listed);
    dictionary = readDictionary();
    patterns = readPatterns();
    for (final String line : lines("blocked-words.txt", false)) {
      if (line.endsWith("*")) {
        blockedStems.add(line.substring(0, line.length() - 1));
      } else if (!line.startsWith("#")) {
        blockedWords.add(line);
      }
    }
    offered = dictionary.entrySet().stream()
        .filter(entry -> entry.getValue() <= RAREST && !blocked(entry.getKey())).toList();
  }

  public List<ListedWord> statutory() {
    return statutory;
  }

  public List<SpellingPattern> patterns(final String band) {
    return patterns.stream().filter(pattern -> pattern.years().equals(band)).toList();
  }

  /** A pattern's name for people, or null when the key is a list rather than a pattern. */
  public String label(final String key) {
    return patterns.stream().filter(pattern -> pattern.key().equals(key))
        .map(SpellingPattern::label).findFirst().orElse(null);
  }

  /** Lower case, straight apostrophes, single spaces: the form two spellings are compared in. */
  public static String normalise(final String text) {
    return text == null ? "" : text.replace('’', '\'').replace('‘', '\'').replace('‐', '-')
        .replaceAll("\\s++", " ").strip().toLowerCase(Locale.UK);
  }

  /** Whether this could be a word on a spelling list. Takes the normalised form. */
  public static boolean spellable(final String word) {
    return word.length() <= MAX_WORD && SPELLABLE.matcher(word).matches();
  }

  /** Whether every part of it is in the dictionary. A "no" asks a person to look, never refuses. */
  public boolean known(final String word) {
    for (final String part : word.split("[ '-]")) {
      if (part.length() > 1 && !dictionary.containsKey(part)
          && statutory.stream().noneMatch(listed -> normalise(listed.text()).equals(part))) {
        return false;
      }
    }
    return true;
  }

  /** How common a word is, or 60 when it is not in the dictionary. */
  public int level(final String word) {
    return dictionary.getOrDefault(word, 60);
  }

  /** Whether any word in the text must not be shown to a child. */
  public boolean blocked(final String text) {
    for (final String part : normalise(text).split("[^a-z]++")) {
      if (blockedWords.contains(part) || blockedStems.stream().anyMatch(part::startsWith)) {
        return true;
      }
    }
    return false;
  }

  /** The first pattern in these years that the word has. */
  public Optional<SpellingPattern> patternOf(final String word, final String band) {
    return patterns(band).stream().filter(pattern -> fits(pattern, word)).findFirst();
  }

  /**
   * Dictionary words with a pattern, commonest first, leaving out the ones already held. Code
   * chooses the words, not a model, so every one is British, real and on the pattern.
   */
  public List<Candidate> candidates(final SpellingPattern pattern, final Collection<String> held,
      final int limit) {
    final boolean lower = pattern.years().equals(LOWER);
    final int rarest = lower ? 35 : RAREST;
    final int longest = lower ? 11 : 14;
    final Set<String> stems = new HashSet<>();
    held.forEach(word -> stems.add(stem(word)));
    return offered.stream()
        .filter(entry -> entry.getValue() <= rarest && entry.getKey().length() <= longest)
        .filter(entry -> !held.contains(entry.getKey()))
        .filter(entry -> fits(pattern, entry.getKey()))
        .sorted(Map.Entry.<String, Integer>comparingByValue()
            .thenComparing(entry -> entry.getKey().length())
            .thenComparing(Comparator.comparing(Map.Entry::getKey)))
        // "charge" and "charges" teach the same thing, so only the commonest form is used.
        .filter(entry -> stems.add(stem(entry.getKey())))
        .limit(limit)
        .map(entry -> new Candidate(entry.getKey(),
            pattern.lettersIn(entry.getKey()).orElse(entry.getKey()), entry.getValue()))
        .toList();
  }

  private boolean fits(final SpellingPattern pattern, final String word) {
    final Optional<String> letters = pattern.lettersIn(word);
    return letters.isPresent() && (!pattern.prefix()
        || dictionary.getOrDefault(word.substring(letters.get().length()), 99) <= 35);
  }

  static String stem(final String word) {
    for (final String ending : List.of("ing", "ed", "es", "s", "d", "e")) {
      if (word.length() > ending.length() + 3 && word.endsWith(ending) && !word.endsWith("ss")) {
        return word.substring(0, word.length() - ending.length());
      }
    }
    return word;
  }

  private static List<ListedWord> list(final String band) {
    final List<ListedWord> words = new ArrayList<>();
    for (final String line : lines("statutory-" + band + ".txt", false)) {
      final String[] parts = line.split("\\|");
      words.add(new ListedWord(parts[0], parts[1], parts[2], band, words.size() + 1));
    }
    return words;
  }

  private static Map<String, Integer> readDictionary() {
    final Map<String, Integer> words = new HashMap<>();
    for (final String line : lines("british-words.txt.gz", true)) {
      final int space = line.indexOf(' ');
      words.put(line.substring(0, space), Integer.valueOf(line.substring(space + 1)));
    }
    return Map.copyOf(words);
  }

  private static List<SpellingPattern> readPatterns() {
    try (InputStream in = open("patterns.json")) {
      return List.of(JsonMapper.shared().readValue(in, SpellingPattern[].class));
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    }
  }

  private static List<String> lines(final String name, final boolean zipped) {
    try (InputStream in = open(name);
        BufferedReader reader = new BufferedReader(new InputStreamReader(
            zipped ? new GZIPInputStream(in) : in, StandardCharsets.UTF_8))) {
      return reader.lines().filter(line -> !line.isBlank()).toList();
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    }
  }

  private static InputStream open(final String name) {
    final InputStream in = WordBook.class.getResourceAsStream("/brainwave/" + name);
    if (in == null) {
      throw new IllegalStateException("Missing resource /brainwave/" + name);
    }
    return in;
  }
}
