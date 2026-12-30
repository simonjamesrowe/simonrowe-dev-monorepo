package com.simonrowe.brainwave.skills;

import static org.assertj.core.api.Assertions.assertThat;

import com.simonrowe.brainwave.skills.SkillQuestion.Ask;
import com.simonrowe.brainwave.skills.SkillQuestion.Verdict;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** Makes hundreds of questions on every skill and checks each one. */
class SkillsTest {

  private static final int EACH = 1500;
  private static final Pattern PLAIN = Pattern.compile("([^?:]+) = \\?");
  /** A worked line such as 12 × 3 = 36, with nothing but a sum on each side. */
  private static final Pattern LINE =
      Pattern.compile("([\\d,.{}/ ()+−×÷²]+) = (−?[\\d,.{}/ ]*[\\d}])");

  static Stream<String> keys() {
    return skills().map(Skill::key);
  }

  private static Stream<Skill> skills() {
    return Stream.of(3, 6).flatMap(year ->
        Stream.concat(Skills.maths(year).stream(), Skills.grammar(year).stream()));
  }

  private static Stream<SkillQuestion> questions(final Skill skill) {
    final Random random = new Random(skill.key().hashCode());
    return Stream.generate(() -> skill.ask(random, random.nextBoolean())).limit(EACH);
  }

  private static Stream<SkillQuestion> questions(final String key) {
    return questions(skills().filter(skill -> skill.key().equals(key)).findFirst()
        .orElseThrow());
  }

  @ParameterizedTest
  @MethodSource("keys")
  void everyQuestionCanBeAnsweredAndExplained(final String key) {
    questions(key).forEach(question -> {
      final String typed = switch (question.ask()) {
        case CHOICE, WORD, FIX -> question.answer();
        case PICK -> question.spots().stream().map(String::valueOf)
            .collect(Collectors.joining(","));
        case NUMBER, FRACTION -> question.answer().replace("{", "").replace("}", "");
      };
      assertThat(question.mark(typed)).as(question.toString()).isEqualTo(Verdict.RIGHT);
      assertThat(question.hint()).isNotBlank();
      assertThat(question.steps()).isNotEmpty();
      assertThat(question.everythingWritten()).allSatisfy(text -> assertThat(text)
          .isNotBlank().doesNotContain("%d", "%s", "null", "  ", " 0 more", " 1 minutes")
          .doesNotContainPattern("(?<![a-z0-9])-\\d").doesNotContainPattern(" a (8|11|18)\\b"));
      if (question.ask() == Ask.CHOICE) {
        assertThat(question.choices()).doesNotHaveDuplicates().contains(question.answer())
            .hasSizeBetween(question.passage() == null ? 3 : 2, 5);
      }
    });
  }

  @ParameterizedTest
  @MethodSource("keys")
  void answersToSumsAreWhatTheSumsComeTo(final String key) {
    questions(key).forEach(question -> {
      final Matcher sum = PLAIN.matcher(question.text());
      if (sum.matches()) {
        assertThat(question.mark(plain(Sum.of(sum.group(1))))).as(question.toString())
            .isIn(Verdict.RIGHT, Verdict.ALMOST);
      }
      question.steps().forEach(step -> {
        final Matcher line = LINE.matcher(step);
        if (line.matches()) {
          assertThat(Sum.of(line.group(1))).as(step).isEqualTo(Sum.of(line.group(2)));
        }
      });
    });
  }

  @ParameterizedTest
  @MethodSource("keys")
  void theWrittenMethodComesToTheSameAnswer(final String key) {
    questions(key).filter(question -> question.layout() != null).forEach(question -> {
      final String layout = question.layout();
      final List<String> numbers = layout.lines()
          .map(line -> line.replaceAll("[^\\d.]", "")).toList();
      final String answer = question.answer().replace(",", "");
      final String working = String.join(" ", numbers) + " " + question.steps();
      assertThat(working.replace(",", "")).as(question.text() + "\n" + layout).contains(answer);
    });
  }

  @ParameterizedTest
  @MethodSource("keys")
  void thereArePlentyOfDifferentOnes(final String key) {
    final Set<String> different = new HashSet<>();
    questions(key).forEach(question -> different.add(question.text() + question.picture()
        + question.passage() + question.answer()));
    assertThat(different).hasSizeGreaterThanOrEqualTo(GrammarBook.FEWEST);
  }

  @Test
  void punctuationIsMarkedForWhereItGoesAndNotForWhichKeyMadeIt() {
    skills().flatMap(SkillsTest::questions).filter(question -> question.ask() == Ask.FIX)
        .distinct().forEach(question -> {
          final String answer = question.answer();
          assertThat(question.mark(answer.replaceAll("[“”]", "\"").replaceAll("[‘’]", "'")))
              .as(answer).isEqualTo(Verdict.RIGHT);
          assertThat(question.mark(answer.replace('“', '‘').replace('”', '’')))
              .as("single speech marks: " + answer).isEqualTo(Verdict.RIGHT);
          assertThat(question.mark(question.passage())).as("unchanged: " + answer)
              .isNotEqualTo(Verdict.RIGHT);
          assertThat(question.mark(answer + " extra")).isNotEqualTo(Verdict.RIGHT);
        });
  }

  @Test
  void whatIsMissingFromPicturesIsMissingFromTheirDescriptions() {
    skills().forEach(skill -> questions(skill)
        .filter(question -> question.picture() != null
            && Set.of("x", "?").stream().anyMatch(question.picture().labels()::contains)
            && question.picture().labels().stream()
                .noneMatch(label -> label.replaceAll("\\D", "").equals(question.answer())))
        .forEach(question -> assertThat(question.picture().description())
            .doesNotContainPattern("\\b" + question.answer() + "\\b")));
  }

  @Test
  void theKeysAreDifferentAndSayWhichYearTheyAreFor() {
    assertThat(skills().map(Skill::key).toList()).doesNotHaveDuplicates()
        .allMatch(key -> key.matches("[yg][36]-[a-z-]+"));
    assertThat(Skills.maths(4)).isEqualTo(Skills.maths(3)).isNotEqualTo(Skills.maths(5));
    assertThat(Skills.named("y6-pie").notepad()).isTrue();
  }

  private static String plain(final Amount amount) {
    return amount.whole() ? amount.top().toString() : amount.top() + "/" + amount.bottom();
  }
}
