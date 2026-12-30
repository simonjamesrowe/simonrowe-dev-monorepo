package com.simonrowe.brainwave;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.simonrowe.brainwave.StoryQuestion.Ask;
import com.simonrowe.brainwave.StoryQuestion.Type;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/**
 * Reads every story that ships with the app. Reading one at all checks that each question has an
 * answer and that its evidence is really in the story; the rest is here.
 */
class StoryBookTest {

  private static final Instant NOW = Instant.parse("2027-01-06T10:00:00Z");
  private static final List<Story> STORIES = StoryBook.read(NOW);

  private static final String SMALL = """
      The Cat
      A new story
      A cat sits down.

      The cat sat on the warm mat.
      It purred.

      Then it slept.

      ---
      """;
  private static final String QUESTION = """
      FIND Where did the cat sit?
      + on the mat
      - on the bed
      - on the roof
      - on the wall
      @ The cat sat
      > It sat on the mat.
      """;

  private static Story parse(final String first) {
    final String rest = (QUESTION + "\n").repeat(StoryBook.QUESTIONS - 1);
    return StoryBook.parse("3-4-01-the-cat.txt", SMALL + first + "\n" + rest, NOW);
  }

  @Test
  void hasTwentyStoriesForEachPairOfYears() {
    assertThat(STORIES.stream().collect(Collectors.groupingBy(Story::band,
        Collectors.mapping(Story::position, Collectors.toList()))))
        .containsOnlyKeys("3-4", "5-6")
        .allSatisfy((band, positions) -> assertThat(positions)
            .doesNotHaveDuplicates().hasSize(20).contains(1, 20));
    assertThat(STORIES).extracting(Story::id).doesNotHaveDuplicates();
  }

  @Test
  void everyStoryIsShortEnoughToReadInOneGo() {
    assertThat(STORIES).allSatisfy(story -> {
      final int words = String.join(" ", story.sentences()).split("\\s++").length;
      assertThat(words).as(story.title()).isBetween(story.verse() ? 60 : 200,
          story.band().equals("3-4") ? 330 : 560);
    });
  }

  /** Each reading asks four, so each four must practise more than one thing. */
  @Test
  void everyFirstReadingAsksMixture() {
    assertThat(STORIES).allSatisfy(story -> {
      for (int start = 0; start < StoryBook.QUESTIONS; start += StoryPlanner.ASKED) {
        final Set<Type> types = story.questions().subList(start, start + StoryPlanner.ASKED)
            .stream().map(StoryQuestion::type).collect(Collectors.toSet());
        assertThat(types).as(story.title() + " from question " + (start + 1))
            .hasSizeGreaterThanOrEqualTo(3);
      }
    });
  }

  /** Choosing the longest answer without reading the story must not work. */
  @Test
  void theLongestAnswerIsNotUsuallyTheRightOne() {
    final List<StoryQuestion> choices = STORIES.stream().flatMap(s -> s.questions().stream())
        .filter(question -> question.ask() == Ask.CHOICE).toList();
    final long longest = choices.stream().filter(question -> {
      final int right = question.answers().getFirst().length();
      return question.choices().stream().filter(each -> each.length() >= right).count() == 1;
    }).count();
    assertThat(longest / (double) choices.size()).isLessThan(0.4);
  }

  /** The straight kind would look out of place, and would not match a word a child copies. */
  @Test
  void writesQuotesTheWayBooksDo() {
    assertThat(STORIES).allSatisfy(story -> {
      final Set<String> said = new HashSet<>(story.sentences());
      story.questions().forEach(question -> {
        said.add(question.text());
        said.add(question.because());
        said.addAll(question.choices());
      });
      assertThat(said).as(story.title()).noneMatch(each -> each.matches(".*['\"].*"));
    });
  }

  @Test
  void readsStoryAndItsQuestions() {
    final Story story = parse("""
        PROVE Which sentence shows that the cat was happy?
        @ It purred
        > Cats purr when they are happy.
        """);

    assertThat(story.id()).isEqualTo("the-cat");
    assertThat(story.paragraphs()).hasSize(2);
    assertThat(story.paragraphOf(1)).isZero();
    assertThat(story.paragraphOf(2)).isEqualTo(1);
    assertThat(story.status()).isEqualTo(Story.Status.WAITING);
    final StoryQuestion question = story.questions().getFirst();
    assertThat(question.ask()).isEqualTo(Ask.SENTENCE);
    assertThat(question.answer(story)).isEqualTo("It purred.");
  }

  @Test
  void refusesQuestionThatDoesNotAddUp() {
    refuses("points at 0 sentences", QUESTION.replace("@ The cat sat", "@ The dog sat"));
    refuses("points at 2 sentences", QUESTION.replace("@ The cat sat", "@ Th"));
    refuses("missing an answer", QUESTION.replace("- on the bed\n", ""));
    refuses("missing an answer", QUESTION.replace("on the bed", "on the roof"));
    refuses("no reason", QUESTION.replace("> It sat on the mat.\n", ""));
    refuses("start with its type", QUESTION.replace("FIND", "Find"));
    refuses("missing an answer", """
        MEANING Find one word that means “hot”.
        = boiling
        @ The cat sat
        > It was a warm mat.
        """);
  }

  private static void refuses(final String why, final String question) {
    assertThatThrownBy(() -> parse(question)).hasMessageContaining(why)
        .hasMessageContaining("3-4-01-the-cat.txt question 1");
  }

  @Test
  void takesWordWithoutItsCapitalOrPunctuation() {
    assertThat(StoryBook.plain("“Help!”")).isEqualTo("help");
    assertThat(StoryBook.plain("didn’t.")).isEqualTo(StoryBook.plain("DIDN'T"));
  }
}
