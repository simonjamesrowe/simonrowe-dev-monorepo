package com.simonrowe.brainwave;

import com.simonrowe.brainwave.Story.Status;
import com.simonrowe.brainwave.StoryQuestion.Ask;
import com.simonrowe.brainwave.StoryQuestion.Type;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

/**
 * Reads the stories that ship with the app, from {@code resources/brainwave/stories}. One file is
 * one story, named {@code 3-4-01-the-lion-and-the-mouse.txt}: its years, its place in the order,
 * and its id.
 *
 * <pre>
 * Title
 * Where it comes from. "(poem)" at the end puts each sentence on a line of its own.
 * What it is about, for the cover
 *
 * One sentence on each line.
 *
 * A blank line starts a new paragraph.
 *
 * ---
 * FIND The question
 * + the right answer        (a question to choose from)
 * - a wrong one
 * = word                    (one word to copy, instead; one line for each that would do)
 * &#64; words from a sentence   (the evidence. For PROVE, any of these sentences is right)
 * > why
 * </pre>
 *
 * <p>Anything that does not add up stops the read and names the file, so a slip in a story is
 * found by the tests rather than by a child.
 */
public final class StoryBook {

  /** Enough for a story to last three readings. */
  static final int QUESTIONS = 12;
  static final int CHOICES = 4;
  private static final String WHERE = "classpath:/brainwave/stories/*.txt";
  private static final Pattern NAME = Pattern.compile("(3-4|5-6)-\\d\\d-[a-z-]++\\.txt");
  private static final String VERSE = "(poem)";

  private StoryBook() {
  }

  /** Adds the stories not already held. One that is held is never changed. */
  public static void seed(final MongoTemplate mongo, final Instant now) {
    final Set<String> held = new HashSet<>(
        mongo.findDistinct(new Query(), "_id", Story.class, String.class));
    final List<Story> missing =
        read(now).stream().filter(story -> held.add(story.id())).toList();
    if (!missing.isEmpty()) {
      mongo.insertAll(missing);
    }
  }

  /** Every story that ships with the app, in order. */
  static List<Story> read(final Instant now) {
    try {
      final List<Story> stories = new ArrayList<>();
      for (final Resource file : new PathMatchingResourcePatternResolver().getResources(WHERE)) {
        stories.add(parse(file.getFilename(), file.getContentAsString(StandardCharsets.UTF_8),
            now));
      }
      stories.sort(Comparator.comparing(Story::band).thenComparingInt(Story::position));
      return stories;
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    }
  }

  static Story parse(final String file, final String text, final Instant now) {
    final String[] halves = text.strip().split("\n---\n", -1);
    if (halves.length != 2 || !NAME.matcher(file).matches()) {
      throw wrong(file, "is not named or laid out as a story");
    }
    final List<String> blocks = List.of(halves[0].strip().split("\n\n++"));
    final List<String> top = blocks.getFirst().lines().map(String::strip).toList();
    if (top.size() != 3 || blocks.size() < 2) {
      throw wrong(file, "needs a title, where it comes from and what it is about");
    }
    final List<List<String>> paragraphs = blocks.subList(1, blocks.size()).stream()
        .map(block -> block.lines().map(String::strip).toList()).toList();
    final List<String> sentences = paragraphs.stream().flatMap(List::stream).toList();
    final List<StoryQuestion> questions = new ArrayList<>();
    for (final String block : halves[1].strip().split("\n\n++")) {
      questions.add(question(file, questions.size() + 1, block.lines().map(String::strip).toList(),
          sentences));
    }
    if (questions.size() != QUESTIONS) {
      throw wrong(file, "has " + questions.size() + " questions");
    }
    final boolean verse = top.get(1).endsWith(VERSE);
    return new Story(file.substring(7, file.length() - 4), file.substring(0, 3),
        Integer.parseInt(file.substring(4, 6)), top.get(0), top.get(2),
        verse ? top.get(1).replace(VERSE, "").strip() : top.get(1), verse, paragraphs, questions,
        Status.WAITING, null, 0, now);
  }

  /** Reads one question, or throws when it does not add up. */
  static StoryQuestion question(final String file, final int number,
      final List<String> lines, final List<String> sentences) {
    final String where = file + " question " + number;
    final String[] asked = lines.getFirst().split(" ", 2);
    if (asked.length != 2 || Arrays.stream(Type.values())
        .noneMatch(type -> type.name().equals(asked[0]))) {
      throw wrong(where, "does not start with its type");
    }
    final Type type = Type.valueOf(asked[0]);
    final List<String> right = after("+", lines);
    final List<String> words = after("=", lines);
    final List<String> choices = new ArrayList<>(right);
    choices.addAll(after("-", lines));
    final List<Integer> evidence = after("@", lines).stream()
        .map(part -> sentenceWith(where, part, sentences)).distinct().toList();
    final List<String> because = after(">", lines);
    final int known = 1 + choices.size() + words.size() + after("@", lines).size()
        + because.size();
    if (known != lines.size() || because.size() != 1) {
      throw wrong(where, "has a line that means nothing, or no reason");
    }
    final Ask ask = type == Type.PROVE ? Ask.SENTENCE : words.isEmpty() ? Ask.CHOICE : Ask.WORD;
    final boolean complete = switch (ask) {
      case CHOICE -> right.size() == 1 && choices.size() == CHOICES
          && new HashSet<>(choices).size() == CHOICES;
      case WORD -> choices.isEmpty() && words.stream().allMatch(wordsOf(sentences)::contains);
      case SENTENCE -> choices.isEmpty() && words.isEmpty() && !evidence.isEmpty();
    };
    // Only a question about the whole story can have nowhere in it to point to.
    final boolean whole = type == Type.SUM_UP || type == Type.PREDICT || type == Type.AUTHOR;
    if (!complete || evidence.isEmpty() && !whole) {
      throw wrong(where, "is missing an answer or its evidence");
    }
    return new StoryQuestion(number, type, ask, asked[1], List.copyOf(choices),
        ask == Ask.CHOICE ? right : words, evidence, because.getFirst(), false);
  }

  private static List<String> after(final String mark, final List<String> lines) {
    return lines.stream().skip(1).filter(line -> line.startsWith(mark + " "))
        .map(line -> line.substring(2).strip()).toList();
  }

  private static int sentenceWith(final String where, final String words,
      final List<String> sentences) {
    final List<String> found =
        sentences.stream().filter(sentence -> sentence.contains(words)).toList();
    if (found.size() != 1) {
      throw wrong(where, "points at " + found.size() + " sentences with \"" + words + "\"");
    }
    return sentences.indexOf(found.getFirst());
  }

  /** Every word used, in the form a typed one is compared in. */
  static Set<String> wordsOf(final List<String> sentences) {
    final Set<String> words = new HashSet<>();
    sentences.forEach(sentence -> Arrays.stream(sentence.split("[\\s—–]++"))
        .map(StoryBook::plain).forEach(words::add));
    return words;
  }

  /** A word without its capital or the punctuation around it. */
  static String plain(final String word) {
    return WordBook.normalise(word).toLowerCase(Locale.UK)
        .replaceAll("^[^a-z0-9]++|[^a-z0-9]++$", "");
  }

  private static IllegalStateException wrong(final String where, final String what) {
    return new IllegalStateException(where + " " + what);
  }
}
