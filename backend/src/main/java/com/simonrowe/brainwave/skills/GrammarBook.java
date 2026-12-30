package com.simonrowe.brainwave.skills;

import com.simonrowe.brainwave.skills.SkillQuestion.Ask;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import org.springframework.core.io.ClassPathResource;

/**
 * Every grammar and punctuation question, read from two files that ship with the app.
 *
 * <p>Language cannot be made up by code as a sum can, so each question is written out. A skill
 * looks like this, and has as many blocks of questions as it needs:
 *
 * <pre>
 * == g3-verbs | Kinds of word | Verbs
 * ! The rule, given as the hint and again with the answer.
 *
 * pick Click on the verb.
 * - The dog [chased] its tail.
 *
 * type Type the word that fits.
 * - She ___ to school yesterday. (go) = went
 *
 * sort What kind of sentence is this? : statement / question / command
 * - Shut the door. = command
 *
 * fix Put in the missing speech marks. : "
 * - "Come here," said Mum.
 *
 * choose Which sentence is right?
 * + We were late.
 * - We was late.
 * </pre>
 *
 * <p>Square brackets mark the words to click in a {@code pick}, and the underlined word in any
 * other. A {@code fix} is shown without the marks named after its colon, or, after {@code =>},
 * put right from exactly what is written. Other answers that are just as right follow
 * {@code ||}, and {@code >} on the next line explains one question better than the rule does.
 */
final class GrammarBook {

  /** Fewer than this and a child would soon know them by heart. */
  static final int FEWEST = 10;
  private static final Pattern BREAK = Pattern.compile("\n\n++");
  static final List<Skill> LOWER = read("3-4");
  static final List<Skill> UPPER = read("5-6");

  private GrammarBook() {
  }

  private static List<Skill> read(final String band) {
    final ClassPathResource file = new ClassPathResource("brainwave/grammar/" + band + ".txt");
    try {
      return parse(file.getContentAsString(StandardCharsets.UTF_8));
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    }
  }

  static List<Skill> parse(final String text) {
    return Arrays.stream(text.strip().split("(?m)^== ")).filter(part -> !part.isBlank())
        .map(GrammarBook::skill).toList();
  }

  private static Skill skill(final String text) {
    final List<String> blocks = List.of(BREAK.split(text.strip()));
    final List<String> top = blocks.getFirst().lines().toList();
    final String[] named = top.getFirst().split(" \\| ");
    if (named.length != 3 || top.size() != 2 || !top.get(1).startsWith("! ")) {
      throw wrong(top.getFirst(), "needs a key, a strand, a name and a rule");
    }
    final String rule = curly(top.get(1).substring(2));
    final List<SkillQuestion> questions = blocks.stream().skip(1)
        .flatMap(block -> block(named[0], block.lines().toList(), rule).stream()).toList();
    if (questions.size() < FEWEST || new HashSet<>(
        questions.stream().map(SkillQuestion::inWords).toList()).size() != questions.size()) {
      throw wrong(named[0], "has too few questions, or the same one twice");
    }
    // Every one of them is in the short test: there is one question on each skill.
    return Skill.head(named[0], named[1], named[2],
        (dice, harder) -> questions.get(dice.from(0, questions.size() - 1)).mixed(dice)).inTest();
  }

  private static List<SkillQuestion> block(final String skill, final List<String> lines,
      final String rule) {
    final String[] first = lines.getFirst().split(" ", 2);
    final String[] asked = first[1].split(" : ", 2);
    final String ask = curly(asked[0]);
    if (first[0].equals("choose")) {
      return List.of(choose(skill, ask, lines, rule));
    }
    final List<SkillQuestion> questions = new ArrayList<>();
    for (int at = 1; at < lines.size(); at++) {
      if (!lines.get(at).startsWith("- ")) {
        throw wrong(skill, "has a line that means nothing: " + lines.get(at));
      }
      final String line = lines.get(at).substring(2);
      final boolean explained = at + 1 < lines.size() && lines.get(at + 1).startsWith("> ");
      final SkillQuestion question = switch (first[0]) {
        case "pick" -> pick(ask, line);
        case "type" -> type(ask, line);
        case "sort" -> sort(ask, line, asked[1]);
        case "fix" -> fix(ask, line, asked.length == 2 ? asked[1] : "");
        default -> throw wrong(skill, "has a block called " + first[0]);
      };
      questions.add(explained ? question.how(rule, curly(lines.get(++at).substring(2)))
          : question.how(rule, rule));
    }
    return questions;
  }

  private static SkillQuestion pick(final String ask, final String line) {
    // A group of words picked together has its brackets round each word.
    final String[] words = line.split(" ");
    final List<Integer> spots = IntStream.range(0, words.length)
        .filter(at -> words[at].contains("[")).boxed().toList();
    final String passage = curly(line.replaceAll("[\\[\\]]", ""));
    final String[] shown = passage.split(" ");
    if (spots.isEmpty()) {
      throw wrong(line, "has nothing to pick");
    }
    return grammar(ask, Ask.PICK, passage, String.join(", ",
        spots.stream().map(at -> SkillQuestion.word(shown[at])).toList()), List.of(), spots,
        List.of());
  }

  private static SkillQuestion type(final String ask, final String line) {
    final String[] halves = halves(line, " = ");
    final List<String> answers = List.of(halves[1].split(" \\|\\| "));
    return grammar(ask, Ask.WORD, curly(halves[0]), curly(answers.getFirst()), List.of(), null,
        answers);
  }

  private static SkillQuestion sort(final String ask, final String line, final String kinds) {
    final String[] halves = halves(line, " = ");
    final List<String> choices = Arrays.stream(kinds.split(" / ")).map(GrammarBook::curly)
        .toList();
    if (!choices.contains(curly(halves[1]))) {
      throw wrong(line, "is not one of " + kinds);
    }
    return grammar(ask, Ask.CHOICE, curly(halves[0]), curly(halves[1]), choices, null, List.of());
  }

  /** Left with straight marks, because those are what the child's keyboard types. */
  private static SkillQuestion fix(final String ask, final String line, final String marks) {
    final String[] halves = line.contains(" => ") ? halves(line, " => ")
        : new String[] {without(marks, line.split(" \\|\\| ")[0]), line};
    final List<String> answers = List.of(halves[1].split(" \\|\\| "));
    if (halves[0].equals(answers.getFirst())) {
      throw wrong(line, "has nothing to put right");
    }
    return grammar(ask, Ask.FIX, halves[0], answers.getFirst(), List.of(), null, answers);
  }

  private static String without(final String marks, final String line) {
    String left = line;
    for (final String mark : marks.split(" ")) {
      left = left.replace(mark, mark.equals("-") ? " " : "");
    }
    return left.replaceAll(" ++", " ").strip();
  }

  private static SkillQuestion choose(final String skill, final String ask,
      final List<String> lines, final String rule) {
    final List<String> choices = new ArrayList<>();
    String why = rule;
    for (final String line : lines.subList(1, lines.size())) {
      if (line.startsWith("> ")) {
        why = curly(line.substring(2));
      } else if (line.startsWith(choices.isEmpty() ? "+ " : "- ")) {
        choices.add(curly(line.substring(2)));
      } else {
        throw wrong(skill, "has a choice out of place: " + line);
      }
    }
    if (choices.size() < 3 || choices.size() > 4) {
      throw wrong(skill, "needs three or four choices for: " + ask);
    }
    return grammar(ask, Ask.CHOICE, null, choices.getFirst(), choices, null, List.of())
        .how(rule, why);
  }

  private static SkillQuestion grammar(final String ask, final Ask kind, final String passage,
      final String answer, final List<String> choices, final List<Integer> spots,
      final List<String> also) {
    return new SkillQuestion(ask, null, kind, choices, null, null, false, answer, null, List.of(),
        null, passage, spots, also);
  }

  private static String[] halves(final String line, final String mark) {
    final String[] halves = line.split(Pattern.quote(mark));
    if (halves.length != 2) {
      throw wrong(line, "needs one" + mark);
    }
    return halves;
  }

  /** Written with straight marks in the file, and shown as a book prints them. */
  static String curly(final String text) {
    return text.replaceAll("(^|[\\s(\\[—–])\"", "$1“").replace('"', '”')
        .replaceAll("(^|[\\s(\\[“])'", "$1‘").replace('\'', '’');
  }

  private static IllegalStateException wrong(final String where, final String what) {
    return new IllegalStateException("Grammar: " + where + " " + what);
  }
}
