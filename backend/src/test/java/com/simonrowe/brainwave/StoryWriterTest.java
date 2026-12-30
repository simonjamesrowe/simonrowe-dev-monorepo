package com.simonrowe.brainwave;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.simonrowe.brainwave.Story.Status;
import com.simonrowe.brainwave.StoryQuestion.Ask;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import tools.jackson.databind.json.JsonMapper;

/** What is kept of a story a model wrote. */
class StoryWriterTest {

  private final ChatModel model = mock(ChatModel.class);
  private final StoryWriter writer = new StoryWriter(model, new BrainwaveProperties(true, "x",
      "x", "m", "s", true, 1, 1, "x", "x", false));

  private static ChatResponse json(final Object value) {
    return new ChatResponse(List.of(new Generation(
        new AssistantMessage(JsonMapper.shared().writeValueAsString(value)))));
  }

  private static Map<String, Object> story(final int sentences) {
    return Map.of("title", "The Loud Clock", "about", "A clock that won't stop.", "paragraphs",
        List.of(IntStream.range(0, sentences).mapToObj(each ->
            "\"It's the clock in room %d again,\" said Bea, and she put it down.".formatted(each))
            .toList()));
  }

  private static Map<String, Object> question(final String kind, final String ask,
      final String text, final String right, final List<String> wrong, final Integer... evidence) {
    return Map.of("kind", kind, "ask", ask, "question", text, "right", right, "wrong", wrong,
        "evidence", List.of(evidence), "why", "It says so.");
  }

  private static List<Map<String, Object>> good(final int count) {
    final List<Map<String, Object>> questions = new ArrayList<>();
    for (int each = 1; each <= count; each++) {
      questions.add(question("FIND", "CHOICE", "Which room, number " + each + "?", "right",
          List.of("one", "two", "three"), each));
    }
    return questions;
  }

  private Story written(final Object story, final Object questions) {
    when(model.call(any(Prompt.class))).thenReturn(json(story),
        json(Map.of("questions", questions)));
    return writer.write("3-4", 21, Set.of("The Lion and the Mouse"), new Random(1),
        Instant.EPOCH);
  }

  @Test
  void keepsTheQuestionsThatFollowTheRulesAndLeavesTheRest() {
    final List<Map<String, Object>> questions = good(9);
    questions.add(1, question("FIND", "CHOICE", "Two choices the same?", "a", List.of("a", "b",
        "c"), 1));
    questions.add(2, question("INFER", "CHOICE", "No evidence?", "a", List.of("b", "c", "d")));
    questions.add(3, question("MEANING", "WORD", "A word that is not there?", "zebra", List.of(),
        1));
    questions.add(question("MEANING", "WORD", "Copy one word.", "Clock", List.of(), 1));
    questions.add(question("PROVE", "SENTENCE", "Which sentence?", "", List.of(), 2, 3, 99));

    final Story story = written(story(20), questions);

    assertThat(story.status()).as("no child sees it unchecked").isEqualTo(Status.WAITING);
    assertThat(story.id()).isEqualTo("new-3-4-21");
    assertThat(story.sentences().getFirst())
        .isEqualTo("“It’s the clock in room 0 again,” said Bea, and she put it down.");
    assertThat(story.questions()).hasSize(11).extracting(StoryQuestion::number)
        .isEqualTo(IntStream.rangeClosed(1, 11).boxed().toList());
    assertThat(story.questions().get(9).answers()).containsExactly("clock");
    assertThat(story.questions().getLast().ask()).isEqualTo(Ask.SENTENCE);
    assertThat(story.questions().getLast().evidence()).containsExactly(1, 2);
  }

  @Test
  void whatCannotBeUsedIsNotStored() {
    assertThatThrownBy(() -> written(story(5), good(12))).as("too short")
        .hasMessageContaining("can’t be used");
    assertThatThrownBy(() -> written(story(20), good(9))).as("too few questions")
        .hasMessageContaining("Only 9 questions");
  }

  @Test
  void quotationMarksAreCurledTheRightWay() {
    assertThat(StoryWriter.tidy(" \"Don't,\"  said Mum. (\"Really!\") the dogs' bowls "))
        .isEqualTo("“Don’t,” said Mum. (“Really!”) the dogs’ bowls");
  }
}
