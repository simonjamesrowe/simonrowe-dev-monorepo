package com.simonrowe.brainwave;

import com.simonrowe.brainwave.Story.Status;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Checks a story before any child sees it, so that nobody has to. A model says whether it suits
 * the age, and answers every question without being told the answers. Code then marks it: a
 * question it gets wrong twice is taken out, because a child could fairly get it wrong too.
 */
@Component
public class StoryJudge {

  /** With fewer than this many questions left, a story would soon ask the same ones again. */
  static final int FEWEST_QUESTIONS = 8;
  private static final int LONGEST_REASON = 200;
  private static final String LETTERS = "ABCD";

  private static final String PROMPT = """
      You check stories for a reading game played by children in England, alone and without a
      grown-up. You are given a story with its sentences numbered, and questions about it.

      - suitable: false only if a primary school in England would not put the story in its library
        for these years, or if it is unkind about a group of people, is not in good English, or
        leaves a child upset. The usual contents of fables, myths and folk tales are suitable:
        tricks, danger, greedy or foolish characters, a fox eating a hen, or a sad ending.
      - reason: if it is not suitable, one plain sentence saying why. Otherwise empty.
      - answers: one entry for every question, using only what the story says.
        - why: a few words on how you know.
        - answer: the letter of the best choice; or, when asked for a word, one word copied from
          the story; or, when asked for a sentence, its number.
      """;

  private static final String SCHEMA = """
      {"type":"object","additionalProperties":false,"required":["suitable","reason","answers"],
       "properties":{"suitable":{"type":"boolean"},"reason":{"type":"string"},
        "answers":{"type":"array","items":{"type":"object","additionalProperties":false,
         "required":["question","why","answer"],
         "properties":{"question":{"type":"integer"},"why":{"type":"string"},
          "answer":{"type":"string"}}}}}}
      """;

  private final BrainwaveModel model;

  public StoryJudge(final BrainwaveModel model) {
    this.model = model;
  }

  /**
   * What the check decided.
   *
   * @param wrong the questions to take out
   * @param note what a grown-up is told, or null when there is nothing to say
   */
  record Verdict(Status status, Set<Integer> wrong, String note) {
  }

  /** What the model said. {@code answers} are by question number. */
  private record Said(boolean suitable, String reason, Map<Integer, String> answers) {
  }

  Verdict judge(final Story story) {
    final Said first = ask(story, story.questions());
    if (!first.suitable()) {
      return new Verdict(Status.LEFT_OUT, Set.of(), first.reason().isBlank()
          ? "The check said it doesn’t suit children this age." : first.reason());
    }
    List<StoryQuestion> wrong = missed(story, story.questions(), first);
    if (!wrong.isEmpty()) {
      wrong = missed(story, wrong, ask(story, wrong));
    }
    final Set<Integer> numbers =
        wrong.stream().map(StoryQuestion::number).collect(Collectors.toSet());
    if (story.questions().size() - numbers.size() < FEWEST_QUESTIONS) {
      return new Verdict(Status.LEFT_OUT, Set.of(),
          "The check got a different answer to too many of its questions.");
    }
    return new Verdict(Status.APPROVED, numbers, numbers.isEmpty() ? null : """
        The check got a different answer to these questions, so no child is asked them: %s."""
        .formatted(numbers.stream().sorted().map(String::valueOf)
            .collect(Collectors.joining(", "))));
  }

  private static List<StoryQuestion> missed(final Story story,
      final List<StoryQuestion> questions, final Said said) {
    return questions.stream().filter(question ->
        !right(story, question, said.answers().getOrDefault(question.number(), ""))).toList();
  }

  private Said ask(final Story story, final List<StoryQuestion> questions) {
    final JsonNode answer;
    try {
      answer = JsonMapper.shared().readTree(
          model.ask(PROMPT, request(story, questions), null, null, SCHEMA));
    } catch (JacksonException malformed) {
      throw new IllegalStateException("The check of " + story.id() + " made no sense", malformed);
    }
    // Cut short or empty is not a verdict. It is tried again, like any other failure.
    // An unsuitable story often comes back with its questions unanswered, which is a verdict.
    if (!answer.path("suitable").isBoolean()
        || answer.path("suitable").asBoolean() && answer.path("answers").isEmpty()) {
      throw new IllegalStateException("The check of " + story.id() + " was not finished");
    }
    final Map<Integer, String> answers = new HashMap<>();
    answer.path("answers").forEach(node -> answers.put(node.path("question").asInt(0),
        node.path("answer").asString("").strip()));
    final String reason = answer.path("reason").asString("").strip();
    return new Said(answer.path("suitable").asBoolean(),
        reason.substring(0, Math.min(reason.length(), LONGEST_REASON)), answers);
  }

  static String request(final Story story, final List<StoryQuestion> questions) {
    final StringBuilder text = new StringBuilder("For Years %s. %s (%s)%n".formatted(
        story.band(), story.title(), story.from()));
    int sentence = 0;
    for (final List<String> paragraph : story.paragraphs()) {
      text.append(System.lineSeparator());
      for (final String each : paragraph) {
        text.append("[%d] %s%n".formatted(++sentence, each));
      }
    }
    for (final StoryQuestion question : questions) {
      text.append("%nQuestion %d. %s%n".formatted(question.number(), question.text()));
      switch (question.ask()) {
        case CHOICE -> {
          final List<String> choices = lettered(question);
          for (int each = 0; each < choices.size(); each++) {
            text.append("%s. %s%n".formatted(LETTERS.charAt(each), choices.get(each)));
          }
        }
        case WORD -> text.append("Answer with one word from the story.%n".formatted());
        case SENTENCE -> text.append("Answer with a sentence's number.%n".formatted());
      }
    }
    return text.toString();
  }

  /** The files put the right answer first, which would give it away. */
  private static List<String> lettered(final StoryQuestion question) {
    final List<String> choices = new ArrayList<>(question.choices());
    choices.sort(null);
    return choices;
  }

  private static boolean right(final Story story, final StoryQuestion question,
      final String answer) {
    return switch (question.ask()) {
      case CHOICE -> {
        final int letter = answer.isEmpty() ? -1 : LETTERS.indexOf(answer.charAt(0));
        yield letter >= 0 && letter < question.choices().size()
            && question.answers().contains(lettered(question).get(letter));
      }
      case WORD -> question.answers().contains(StoryBook.plain(answer));
      case SENTENCE -> {
        final String number = answer.replaceAll("[^0-9]", "");
        yield !number.isEmpty() && number.length() <= 3
            && question.evidence().contains(Integer.parseInt(number) - 1);
      }
    };
  }
}
