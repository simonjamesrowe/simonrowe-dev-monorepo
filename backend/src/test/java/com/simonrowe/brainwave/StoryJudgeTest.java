package com.simonrowe.brainwave;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.simonrowe.brainwave.Story.Status;
import com.simonrowe.brainwave.StoryJudge.Verdict;
import com.simonrowe.brainwave.StoryQuestion.Ask;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** The model only answers. Whether a story goes in is worked out here, from the answers. */
class StoryJudgeTest {

  private static final Story STORY = StoryBook.read(Instant.EPOCH).getFirst();

  private final BrainwaveModel model = mock(BrainwaveModel.class);
  private final StoryJudge judge = new StoryJudge(model);

  private void says(final String... answers) {
    when(model.ask(any(), any(), any(), any(), any())).thenReturn(answers[0],
        List.of(answers).subList(1, answers.length).toArray(String[]::new));
  }

  /** Every question answered rightly, apart from the ones named. */
  private static String answers(final Integer... wrong) {
    final Set<Integer> missed = Set.of(wrong);
    return """
        {"suitable":true,"reason":"","answers":[%s]}""".formatted(STORY.questions().stream()
        .map(question -> """
            {"question":%d,"why":"","answer":"%s"}""".formatted(question.number(),
            missed.contains(question.number()) ? "?" : rightAnswer(question)))
        .collect(Collectors.joining(",")));
  }

  private static String rightAnswer(final StoryQuestion question) {
    return switch (question.ask()) {
      case CHOICE -> String.valueOf("ABCD".charAt(question.choices().stream().sorted().toList()
          .indexOf(question.answers().iterator().next())));
      case WORD -> question.answers().iterator().next().toUpperCase();
      case SENTENCE -> "[" + (question.evidence().iterator().next() + 1) + "]";
    };
  }

  @Test
  void suitableStoryWithEveryAnswerRightGoesIn() {
    says(answers());

    assertThat(judge.judge(STORY)).isEqualTo(new Verdict(Status.APPROVED, Set.of(), null));
    verify(model, times(1)).ask(any(), any(), any(), any(), any());
  }

  @Test
  void questionMissedTwiceIsTakenOutAndOneMissedOnceIsNot() {
    says(answers(2, 5), answers(5));

    final Verdict verdict = judge.judge(STORY);

    assertThat(verdict.status()).isEqualTo(Status.APPROVED);
    assertThat(verdict.wrong()).containsExactly(5);
    assertThat(verdict.note()).endsWith("no child is asked them: 5.");
    final ArgumentCaptor<String> asked = ArgumentCaptor.captor();
    verify(model, times(2)).ask(any(), asked.capture(), any(), any(), any());
    assertThat(asked.getValue()).as("only the missed ones are asked again")
        .contains("Question 2.", "Question 5.").doesNotContain("Question 1.", "Question 3.");
  }

  @Test
  void storyWithTooFewGoodQuestionsIsLeftOut() {
    says(answers(1, 2, 3, 4), answers(1, 2, 3, 4));
    assertThat(judge.judge(STORY).status()).as("eight are enough").isEqualTo(Status.APPROVED);

    says(answers(1, 2, 3, 4, 5), answers(1, 2, 3, 4, 5));
    assertThat(judge.judge(STORY)).isEqualTo(new Verdict(Status.LEFT_OUT, Set.of(),
        "The check got a different answer to too many of its questions."));
  }

  @Test
  void unsuitableStoryIsLeftOutWithTheReasonHoweverItsQuestionsWent() {
    says("{\"suitable\":false,\"reason\":\"It is cruel.\",\"answers\":[]}");

    assertThat(judge.judge(STORY))
        .isEqualTo(new Verdict(Status.LEFT_OUT, Set.of(), "It is cruel."));
  }

  @Test
  void answerThatWasNotFinishedDecidesNothing() {
    for (final String broken : List.of("sorry", "{}", """
        {"suitable":true,"reason":"","answers":[]}""")) {
      says(broken);
      assertThatThrownBy(() -> judge.judge(STORY)).isInstanceOf(IllegalStateException.class);
    }
  }

  @Test
  void answersAreNotGivenAway() {
    final String request = StoryJudge.request(STORY, STORY.questions());

    assertThat(request).contains("[1] " + STORY.sentences().getFirst());
    for (final StoryQuestion question : STORY.questions()) {
      assertThat(request).contains(question.text()).doesNotContain(question.because());
      if (question.ask() == Ask.CHOICE) {
        assertThat(request).as("in an order that says nothing about which is right")
            .contains("A. " + question.choices().stream().sorted().findFirst().orElseThrow());
      }
    }
  }
}
