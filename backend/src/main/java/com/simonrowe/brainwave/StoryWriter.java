package com.simonrowe.brainwave;

import com.simonrowe.brainwave.Story.Status;
import com.simonrowe.meals.MealsModel;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.StreamSupport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Writes a new story and its questions, so that a child never runs out of things to read. Code
 * picks what it is about, and keeps only the questions that follow the rules in
 * {@link StoryBook}. What comes out waits for {@link StoryJudge}, as every other story does.
 */
@Component
public class StoryWriter {

  /** How a grown-up, and the daily limit, can tell a story this wrote. */
  static final String FROM = "Written for this game";
  private static final Duration TIMEOUT = Duration.ofSeconds(90);
  private static final int ASK_FOR = 14;
  private static final int FEWEST_QUESTIONS = 10;
  private static final int LONGEST_TITLE = 60;
  private static final Logger LOG = LoggerFactory.getLogger(StoryWriter.class);

  private static final List<String> KINDS = List.of(
      "a funny story in which a small mistake grows", "a mystery with a clue the reader can spot",
      "an adventure in a real kind of place", "a story about two people who become friends",
      "a story told by somebody who has got something wrong", "a gentle ghost story",
      "a story with one impossible thing in an ordinary place", "a fable set today",
      "a story about someone learning to do something hard", "a story set in the past in Britain",
      "a science fiction story with one new invention", "a story about looking after an animal");
  private static final List<String> PLACES = List.of(
      "a swimming pool", "an allotment", "a night bus", "a lighthouse", "a school library",
      "a canal boat", "a market stall", "a museum after closing time", "a mountain hut",
      "a train that has stopped", "a village hall", "a bakery before dawn", "a harbour in fog",
      "a rooftop garden", "a repair shop", "a city farm", "a caravan park in the rain",
      "an attic", "a football ground", "a post office", "a wood in winter", "a theatre",
      "a ferry", "a street during a power cut");
  private static final List<String> THINGS = List.of(
      "a key that fits nothing", "a borrowed coat", "a very old map", "a missing sandwich",
      "a letter with the wrong name", "a loud clock", "a broken bicycle", "a stubborn goat",
      "a torch", "a jar of buttons", "a kite", "a bet", "a secret recipe", "a lost glove",
      "a robot that takes things literally", "a parrot", "a promise", "a drum", "a snow globe",
      "a photograph with someone missing", "an egg", "a silver whistle", "a wrong turning",
      "a coin from another country");

  private static final String STORY_PROMPT = """
      You write short stories for a reading game played by children in England, as good as the
      ones in a school library. Write one story from the ingredients given.

      - Use British English and curly quotation marks: “ ” and ’.
      - It must be a complete story: somebody wants something, something gets in the way, and the
        ending is earned, a little surprising, and never a lesson spelled out.
      - Show how people feel through what they do and say, and leave something for the reader to
        work out. Choose exact, concrete words. No clichés, and no "little did they know".
      - Nothing frightening, cruel, romantic or about death, weapons, religion, brands, phones or
        social media. No real people. Children in it stay safe and do nothing a parent would
        worry about a reader copying.
      - Give the characters first names from the many backgrounds you would find in a British
        school. Do not use Tilly, Omar, Emil or Leila.
      - paragraphs: the story in order. Each paragraph is a list of its sentences, one whole
        sentence in each item. Speech stays with its "said". No sentence appears twice.
      - title: at most five words. about: one sentence for the cover that gives nothing away.
      """;

  private static final String STORY_SCHEMA = """
      {"type":"object","additionalProperties":false,"required":["title","about","paragraphs"],
       "properties":{"title":{"type":"string"},"about":{"type":"string"},
        "paragraphs":{"type":"array","items":{"type":"array","items":{"type":"string"}}}}}
      """;

  private static final String QUESTIONS_PROMPT = """
      You write reading questions for children in England, in the style of the Key Stage 2 SATs.
      You are given a story with its sentences numbered. Write %d questions about it, in an order
      that mixes the kinds, using every kind at least once and PROVE and INFER at least twice.

      Kinds:
      - FIND: something the story says outright.
      - MEANING: what a word or phrase means in this story, quoting it.
      - INFER: something the story shows without saying.
      - PROVE: starts "Which sentence shows that". Answered by choosing a sentence.
      - PREDICT: what would probably happen next.
      - SUM_UP: what the whole story is mostly about, or the best other title.
      - AUTHOR: why the author chose a word, a comparison or a way of telling it.

      For each question:
      - ask: SENTENCE for every PROVE question, and never for another kind. WORD for one or two
        MEANING questions, worded: Find one word that means “…”, and copy it. Otherwise CHOICE.
      - right: for CHOICE, the one right answer. For WORD, the word exactly as it is in the
        story. For SENTENCE, empty.
      - wrong: for CHOICE, three answers that a careless reader might choose, that a careful
        reader can be sure are wrong, and that are about as long as the right one. Otherwise
        empty.
      - evidence: the numbers of the sentences that show it. For PROVE, every sentence that a
        fair teacher would accept, at most three. Empty only for PREDICT, SUM_UP and AUTHOR.
      - why: one short sentence, written to the child, explaining the answer from the story.

      Ask only what can be answered from the story, where one answer is clearly the best. Do not
      give one question's answer away in another. Never mention a sentence's number in words. Use
      British English and curly quotation marks.
      """.formatted(ASK_FOR);

  private static final String QUESTIONS_SCHEMA = """
      {"type":"object","additionalProperties":false,"required":["questions"],"properties":{
       "questions":{"type":"array","items":{"type":"object","additionalProperties":false,
        "required":["kind","question","ask","right","wrong","evidence","why"],"properties":{
         "kind":{"type":"string","enum":["FIND","MEANING","INFER","PROVE","PREDICT","SUM_UP",
          "AUTHOR"]},"question":{"type":"string"},
         "ask":{"type":"string","enum":["CHOICE","WORD","SENTENCE"]},"right":{"type":"string"},
         "wrong":{"type":"array","items":{"type":"string"}},
         "evidence":{"type":"array","items":{"type":"integer"}},"why":{"type":"string"}}}}}}
      """;

  private final MealsModel model;

  public StoryWriter(final ChatModel chatModel, final BrainwaveProperties properties) {
    this.model = new MealsModel(chatModel, properties.storyModel());
  }

  /**
   * Writes one story, or throws when what came back cannot be used.
   *
   * @param titles the titles already held, so that it is not one of those again
   */
  Story write(final String band, final int position, final Set<String> titles,
      final Random random, final Instant now) {
    final boolean younger = band.equals("3-4");
    final JsonNode story = ask(STORY_PROMPT, """
        For Years %s, who are %s. Write %s.
        Ingredients: %s; %s; %s.
        Titles already used: %s.
        """.formatted(band, younger ? "7 to 9 years old" : "9 to 11 years old", younger
            ? "250 to 330 words, mostly short sentences, with a few harder words it makes clear"
            : "450 to 600 words, with sentences of varied length and some ambitious vocabulary",
        pick(KINDS, random), pick(PLACES, random), pick(THINGS, random),
        String.join("; ", titles)), STORY_SCHEMA);
    final String title = text(story, "title");
    final List<List<String>> paragraphs = StreamSupport
        .stream(story.path("paragraphs").spliterator(), false)
        .map(paragraph -> StreamSupport.stream(paragraph.spliterator(), false)
            .map(sentence -> tidy(sentence.asString(""))).filter(line -> !line.isEmpty()).toList())
        .filter(paragraph -> !paragraph.isEmpty()).toList();
    final List<String> sentences = paragraphs.stream().flatMap(List::stream).toList();
    final int words = String.join(" ", sentences).split(" ").length;
    if (title.isEmpty() || title.length() > LONGEST_TITLE || titles.contains(title)
        || text(story, "about").isEmpty() || words < (younger ? 180 : 330) || words > 800) {
      throw new IllegalStateException("The story “%s” of %d words can’t be used"
          .formatted(title, words));
    }
    final List<StoryQuestion> questions = questions(title, paragraphs, sentences);
    if (questions.size() < FEWEST_QUESTIONS) {
      throw new IllegalStateException("Only %d questions about “%s” can be used"
          .formatted(questions.size(), title));
    }
    LOG.info("Brainwave wrote the story “{}” for Years {}: {} words, {} questions", title, band,
        words, questions.size());
    return new Story("new-%s-%d".formatted(band, position), band, position,
        title, text(story, "about"), FROM, false, paragraphs, questions, Status.WAITING, null, 0,
        now);
  }

  private List<StoryQuestion> questions(final String title, final List<List<String>> paragraphs,
      final List<String> sentences) {
    final StringBuilder shown = new StringBuilder(title).append('\n');
    int number = 0;
    for (final List<String> paragraph : paragraphs) {
      shown.append('\n');
      for (final String sentence : paragraph) {
        shown.append("[%d] %s%n".formatted(++number, sentence));
      }
    }
    final List<StoryQuestion> kept = new ArrayList<>();
    final Set<String> asked = new HashSet<>();
    ask(QUESTIONS_PROMPT, shown.toString(), QUESTIONS_SCHEMA).path("questions").forEach(node -> {
      if (kept.size() < StoryBook.QUESTIONS && asked.add(text(node, "question"))) {
        try {
          kept.add(StoryBook.question(title, kept.size() + 1, lines(node, sentences), sentences));
        } catch (IllegalStateException unusable) {
          LOG.info("Left out a question: {}", unusable.getMessage());
        }
      }
    });
    return kept;
  }

  /** A question the way the story files hold it, so that it is read by the same rules. */
  private static List<String> lines(final JsonNode node, final List<String> sentences) {
    final List<String> lines = new ArrayList<>();
    lines.add(text(node, "kind") + " " + text(node, "question"));
    final String right = text(node, "right");
    switch (text(node, "ask")) {
      case "CHOICE" -> {
        lines.add("+ " + right);
        node.path("wrong").forEach(wrong -> lines.add("- " + tidy(wrong.asString(""))));
      }
      case "WORD" -> lines.add("= " + StoryBook.plain(right));
      default -> { }
    }
    node.path("evidence").forEach(place -> {
      final int sentence = place.asInt(0);
      if (sentence >= 1 && sentence <= sentences.size()) {
        lines.add("@ " + sentences.get(sentence - 1));
      }
    });
    lines.add("> " + text(node, "why"));
    return lines;
  }

  private JsonNode ask(final String instructions, final String text, final String schema) {
    return JsonMapper.shared()
        .readTree(model.structured(instructions, text, null, null, schema, TIMEOUT));
  }

  private static String text(final JsonNode node, final String field) {
    return tidy(node.path(field).asString(""));
  }

  /** On one line, with curly quotation marks whatever the model used. */
  static String tidy(final String text) {
    return text.strip().replaceAll("\\s++", " ").replaceAll("(?<=^|[ (—])\"", "“")
        .replace('"', '”').replaceAll("(?<=^|[ (—“])'(?=\\p{L}[^']*')", "‘").replace('\'', '’');
  }

  private static String pick(final List<String> from, final Random random) {
    return from.get(random.nextInt(from.size()));
  }
}
