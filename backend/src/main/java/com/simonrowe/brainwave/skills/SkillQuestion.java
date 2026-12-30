package com.simonrowe.brainwave.skills;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * One maths or grammar question with its answer and how to work it out. Fractions are written
 * {@code {3/4}} in every piece of text, and the browser stacks them.
 *
 * @param choices what to pick from, when it is not typed
 * @param before written in front of the answer box, such as a pound sign
 * @param after written behind it, such as cm
 * @param simplest whether only a fraction in its lowest terms will do
 * @param hint shown after a first go that was wrong
 * @param steps how to work it out, shown once it is over
 * @param layout the written method as it would look on paper, or null
 * @param passage the sentence being asked about, or null. A word in square brackets is underlined
 * @param spots which of its words, counted from 0, are to be picked. Never sent to the browser
 * @param also other ways of writing the answer that are just as right
 */
public record SkillQuestion(String text, Picture picture, Ask ask, List<String> choices,
    String before, String after, boolean simplest, String answer, String hint,
    List<String> steps, String layout, String passage, List<Integer> spots,
    List<String> also) {

  private static final Pattern WRITTEN = Pattern.compile("(\\d++)\\s*+/\\s*+(\\d++)");
  private static final int LONGEST = 300;

  /** A round stored before there was grammar has none of the last three. */
  public SkillQuestion {
    spots = spots == null ? List.of() : spots;
    also = also == null ? List.of() : also;
  }

  /** How it is answered. */
  public enum Ask {
    NUMBER, FRACTION, CHOICE,
    /** A word or two, typed. */
    WORD,
    /** The words to click on in the passage. */
    PICK,
    /** The passage typed out again with its punctuation put right. */
    FIX
  }

  /** What was made of an answer. */
  public enum Verdict {
    /** The right amount, but not in the form asked for. It does not use up a go. */
    ALMOST,
    RIGHT, WRONG,
    /** Not something that could be an answer. It does not use up a go. */
    UNREADABLE
  }

  static SkillQuestion number(final String text, final Amount answer) {
    return maths(text, Ask.NUMBER, List.of(), answer.asDecimal());
  }

  static SkillQuestion number(final String text, final long answer) {
    return number(text, Amount.of(answer));
  }

  static SkillQuestion fraction(final String text, final Amount answer) {
    return maths(text, Ask.FRACTION, List.of(), answer.asFraction());
  }

  /** Answered with the fraction as it comes, such as 2/4, though 1/2 is right as well. */
  static SkillQuestion fraction(final String text, final int top, final int bottom) {
    return maths(text, Ask.FRACTION, List.of(), "{%d/%d}".formatted(top, bottom));
  }

  static SkillQuestion choice(final String text, final String answer,
      final List<String> choices) {
    return maths(text, Ask.CHOICE, choices, answer);
  }

  private static SkillQuestion maths(final String text, final Ask ask,
      final List<String> choices, final String answer) {
    return new SkillQuestion(text, null, ask, List.copyOf(choices), null, null, false, answer,
        null, List.of(), null, null, null, null);
  }

  SkillQuestion inSimplestForm() {
    return new SkillQuestion(text, picture, ask, choices, before, after, true, answer, hint,
        steps, layout, passage, spots, also);
  }

  SkillQuestion showing(final Picture shown) {
    return new SkillQuestion(text, shown, ask, choices, before, after, simplest, answer, hint,
        steps, layout, passage, spots, also);
  }

  /**
   * With its choices in another order, because a chosen sentence is written with the right one
   * first. The kinds that sentences are sorted into always stay in the same order.
   */
  SkillQuestion mixed(final Dice dice) {
    return ask != Ask.CHOICE || passage != null ? this
        : new SkillQuestion(text, picture, ask, dice.shuffled(choices), before, after, simplest,
            answer, hint, steps, layout, null, spots, also);
  }

  /** An answer in pounds, written with both digits of the pence: 8.50. */
  SkillQuestion pounds() {
    return new SkillQuestion(text, picture, ask, choices, "£", after, simplest,
        answer.matches("\\d+\\.\\d") ? answer + "0" : answer, hint, steps, layout, passage,
        spots, also);
  }

  SkillQuestion in(final String unit) {
    return new SkillQuestion(text, picture, ask, choices, before, unit, simplest, answer, hint,
        steps, layout, passage, spots, also);
  }

  SkillQuestion how(final String firstHint, final String... worked) {
    return new SkillQuestion(text, picture, ask, choices, before, after, simplest, answer,
        firstHint, List.of(worked), layout, passage, spots, also);
  }

  SkillQuestion laidOut(final String method) {
    return new SkillQuestion(text, picture, ask, choices, before, after, simplest, answer, hint,
        steps, method, passage, spots, also);
  }

  /** Marks an answer. Any way of writing the same amount is right, as it is in the real test. */
  public Verdict mark(final String typed) {
    return switch (ask) {
      case NUMBER, FRACTION -> markAmount(typed);
      case CHOICE -> !choices.contains(typed) ? Verdict.UNREADABLE : verdict(typed.equals(answer));
      case WORD -> {
        final String given =
            plain(typed).toLowerCase(Locale.UK).replaceAll("[.!?,]++$", "").strip();
        yield given.isEmpty() || given.length() > LONGEST ? Verdict.UNREADABLE
            : verdict(accepted().anyMatch(each -> each.equalsIgnoreCase(given)));
      }
      case PICK -> {
        final List<Integer> picked = picked(typed);
        yield picked.size() != spots.size() ? Verdict.UNREADABLE : verdict(picked.equals(spots));
      }
      case FIX -> {
        final String given = plain(typed);
        yield given.equals(plain(passage)) || !letters(given).equals(letters(passage))
            ? Verdict.UNREADABLE : verdict(accepted().anyMatch(given::equals));
      }
    };
  }

  private static Verdict verdict(final boolean right) {
    return right ? Verdict.RIGHT : Verdict.WRONG;
  }

  private Stream<String> accepted() {
    return Stream.concat(Stream.of(answer), also.stream())
        .map(SkillQuestion::plain);
  }

  private Verdict markAmount(final String typed) {
    final Amount given = Amount.read(typed).orElse(null);
    if (given == null) {
      return Verdict.UNREADABLE;
    }
    if (!given.equals(value())) {
      return Verdict.WRONG;
    }
    final boolean asFraction = typed.contains("/");
    if (ask == Ask.NUMBER) {
      return asFraction ? Verdict.ALMOST : Verdict.RIGHT;
    }
    return simplest && !lowest(typed) ? Verdict.ALMOST : Verdict.RIGHT;
  }

  /**
   * The whole question, with its picture described, so it still makes sense later on its own.
   * Many grammar questions ask the same thing of different sentences, so those are part of it.
   */
  public String inWords() {
    return Stream.of(text, picture == null ? "" : picture.description(),
        passage == null ? "" : passage, passage != null || ask != Ask.CHOICE ? ""
            : choices.stream().sorted().collect(Collectors.joining(" / ", "(", ")")))
        .filter(part -> !part.isEmpty()).collect(Collectors.joining(" "));
  }

  /** What to say about an answer that did not use up a go. */
  public String note(final Verdict verdict, final String typed) {
    return switch (ask) {
      case NUMBER -> verdict == Verdict.ALMOST
          ? "That’s the right amount. Now write it without a fraction."
          : "Type a number, such as 24, 3.5 or 3/4.";
      case FRACTION -> verdict == Verdict.ALMOST
          ? "That’s the right amount. Now write it as a fraction in its simplest form."
          : "Type a number, such as 24, 3.5 or 3/4.";
      case CHOICE -> "Choose one of the answers.";
      case WORD -> "Type your answer first.";
      case PICK -> spots.size() == 1 ? "Click on one word."
          : "Click on %d words. Click one again to let it go.".formatted(spots.size());
      case FIX -> plain(typed).equals(plain(passage))
          ? "You haven’t changed anything yet."
          : "Only the punctuation and capital letters need changing. Check the words still match.";
    };
  }

  /** The answer given, in words a grown-up can read later. */
  public String said(final String typed) {
    if (ask != Ask.PICK) {
      return typed.strip();
    }
    final String[] words = passage.split(" ");
    return picked(typed).stream().map(spot -> word(words[spot])).collect(Collectors.joining(", "));
  }

  /** Which words were clicked, in order. Anything that is not one of them is ignored. */
  private List<Integer> picked(final String typed) {
    final int words = passage.split(" ").length;
    return List.copyOf(Arrays.stream(typed.split(",")).map(String::strip)
        .filter(each -> each.matches("\\d{1,3}")).map(Integer::valueOf)
        .filter(each -> each < words).collect(Collectors.toCollection(TreeSet::new)));
  }

  /** A word without the punctuation around it. */
  static String word(final String written) {
    return written.replaceAll("^[^\\p{L}\\p{N}]++|[^\\p{L}\\p{N}]++$", "");
  }

  /**
   * Curly or straight, long dash or short: which one a keyboard makes is not the child's doing.
   * Single speech marks are as good as double ones, and never follow a letter as an apostrophe can.
   */
  static String plain(final String typed) {
    return typed.replaceAll("[“”„]", "\"").replaceAll("[‘’`´]", "'").replaceAll("[–—]", "-")
        .replaceAll("(?<![^\\s(])'(?=\\p{L})|(?<=[.,!?…])'", "\"")
        .replace("...", "…").replaceAll("\\s++", " ").strip();
  }

  private static String letters(final String typed) {
    return typed.toLowerCase(Locale.UK).replaceAll("[^\\p{L}\\p{N}]", "");
  }

  private Amount value() {
    return Amount.read(answer.replace("{", "").replace("}", "")).orElseThrow();
  }

  /** Whether the fraction typed goes no simpler. The fraction in a mixed number counts too. */
  private static boolean lowest(final String typed) {
    final Matcher written = WRITTEN.matcher(typed);
    return written.find() && Amount.of(Long.parseLong(written.group(1)),
        Long.parseLong(written.group(2))).bottom().longValue()
        == Long.parseLong(written.group(2));
  }

  /** Every piece of text, for a test to look at. */
  List<String> everythingWritten() {
    final List<String> all = new ArrayList<>(steps);
    all.addAll(choices);
    all.add(text);
    all.add(answer);
    all.add(hint);
    return all;
  }
}
