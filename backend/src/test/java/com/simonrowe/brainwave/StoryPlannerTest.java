package com.simonrowe.brainwave;

import static org.assertj.core.api.Assertions.assertThat;

import com.simonrowe.brainwave.StoryPlanner.Past;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** What to read next and what to ask, over weeks. */
class StoryPlannerTest {

  private static final LocalDate MONDAY = LocalDate.parse("2027-01-11");
  private static final List<Story> STORIES = StoryBook.read(Instant.EPOCH).subList(0, 6);

  private final List<ReadingAttempt> goes = new ArrayList<>();

  private Map<String, Past> past() {
    return StoryPlanner.past(goes);
  }

  private Story next(final LocalDate day) {
    return StoryPlanner.next(STORIES, past(), day).orElseThrow();
  }

  private List<Integer> read(final Story story, final LocalDate day, final Integer... wrong) {
    final List<Integer> asked = StoryPlanner.questions(story, past().get(story.id()), day)
        .stream().map(StoryQuestion::number).toList();
    asked.forEach(number -> goes.add(new ReadingAttempt(day + story.id() + number, "f", "pip",
        "r", 0, 1, story.id(), story.title(), number, story.questions().get(number - 1).type(),
        "q", "a", "a", !List.of(wrong).contains(number), 0, day.toString(),
        day.atTime(16, goes.size() % 60).atZone(SchoolDay.LONDON).toInstant())));
    return asked;
  }

  @Test
  void threeNewStoriesEachWeekThenOldOnesWithNewQuestions() {
    for (int story = 0; story < 3; story++) {
      final Story chosen = next(MONDAY);
      assertThat(chosen).isEqualTo(STORIES.get(story));
      assertThat(read(chosen, MONDAY)).containsExactly(1, 2, 3, 4);
    }
    assertThat(StoryPlanner.fresh(STORIES, past(), MONDAY.plusDays(1))).isEmpty();
    final Story again = next(MONDAY.plusDays(1));
    assertThat(again).as("the one read longest ago").isEqualTo(STORIES.getFirst());
    assertThat(read(again, MONDAY.plusDays(1))).containsExactly(5, 6, 7, 8);

    assertThat(next(MONDAY.plusWeeks(1))).as("a new week").isEqualTo(STORIES.get(3));
  }

  @Test
  void neverRunsOutEvenWithOneStoryReadManyTimesDaily() {
    final List<Story> one = STORIES.subList(0, 1);
    for (int reading = 0; reading < 10; reading++) {
      assertThat(StoryPlanner.next(one, past(), MONDAY)).contains(one.getFirst());
      assertThat(read(one.getFirst(), MONDAY)).hasSize(StoryPlanner.ASKED);
    }
    assertThat(StoryPlanner.next(List.of(), past(), MONDAY)).isEmpty();
  }

  @Test
  void missedQuestionsComeBackBeforeTheOnesAnsweredRight() {
    final Story story = STORIES.getFirst();
    read(story, MONDAY, 2);
    read(story, MONDAY.plusDays(1), 5, 7);
    read(story, MONDAY.plusDays(2));

    assertThat(past().get(story.id()).finished(story)).isFalse();
    assertThat(read(story, MONDAY.plusDays(3))).contains(2, 5, 7);
    assertThat(past().get(story.id()).finished(story)).isTrue();
  }

  @Test
  void storyFromWeeksAgoComesBeforeOneReadLately() {
    final List<Story> two = STORIES.subList(0, 2);
    for (int reading = 0; reading < 3; reading++) {
      read(two.get(0), MONDAY);
    }
    read(two.get(1), MONDAY.plusDays(10));

    assertThat(StoryPlanner.next(two, past(), MONDAY.plusDays(11)))
        .as("still has questions nobody has asked").contains(two.get(1));
    assertThat(StoryPlanner.next(two, past(), MONDAY.plusDays(25)))
        .as("long enough ago to come to afresh").contains(two.get(0));
  }

  @Test
  void questionTakenOutIsNeitherAskedNorNeededToFinish() {
    final Story story = STORIES.getFirst();
    final StoryQuestion first = story.questions().getFirst();
    final List<StoryQuestion> questions = new ArrayList<>(story.questions());
    questions.set(0, new StoryQuestion(1, first.type(), first.ask(), first.text(),
        first.choices(), first.answers(), first.evidence(), first.because(), true));
    final Story without = new Story(story.id(), story.band(), story.position(), story.title(),
        story.about(), story.from(), story.verse(), story.paragraphs(), questions,
        story.status(), null, 0, story.createdAt());

    assertThat(read(without, MONDAY)).containsExactly(2, 3, 4, 5);
    read(without, MONDAY);
    read(without, MONDAY);
    assertThat(past().get(story.id()).finished(without)).isTrue();
  }
}
