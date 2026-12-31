package com.simonrowe.brainwave;

import com.simonrowe.brainwave.Paper.Asked;
import com.simonrowe.brainwave.Paper.Kind;
import com.simonrowe.brainwave.SkillRound.Item;
import com.simonrowe.brainwave.skills.Skill;
import com.simonrowe.brainwave.skills.Skills;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Timed practice papers for Year 6. Unlike a round, a child can go back and change an answer, and
 * nothing is marked until the end. The time is kept here, so closing the laptop does not stop it.
 *
 * <p>Marking a paper counts every answer in the ordinary way too, so what went wrong in one comes
 * round again in practice.
 */
@Service
public class PaperService {

  /** Only Year 6 sit them. */
  static final int YEAR = 6;
  private static final int STORY_QUESTIONS = 12;
  private static final int MAX_TYPED = 400;
  private static final int SHOWN = 30;
  /** For an answer already on its way when the time ran out. */
  private static final Duration GRACE = Duration.ofSeconds(10);

  private final MongoTemplate mongo;
  private final PlayService play;
  private final MathsGame maths;
  private final GrammarGame grammar;
  private final ReadingService reading;
  private final StoryShelf shelf;
  private final Clock clock;
  private final Random random = new Random();

  public PaperService(final BrainwaveMongo mongo, final PlayService play, final MathsGame maths,
      final GrammarGame grammar, final ReadingService reading, final StoryShelf shelf,
      final Clock clock) {
    this.mongo = mongo.template();
    this.play = play;
    this.maths = maths;
    this.grammar = grammar;
    this.reading = reading;
    this.shelf = shelf;
    this.clock = clock;
  }

  /** How long one version of a paper is. */
  public record Length(int questions, int minutes) {
    static Length of(final Kind kind, final boolean full) {
      return new Length(kind.questions(full), kind.minutes(full));
    }
  }

  /** A paper to choose. */
  public record Choice(Kind kind, String title, Length small, Length full) {
  }

  /** One that has been sat. */
  public record Result(String id, String title, boolean full, int right, int total, String day) {
  }

  /**
   * The papers page.
   *
   * @param sitting the name of the one being sat now, or null
   */
  public record Overview(List<Choice> papers, String sitting, List<Result> results) {
  }

  /** One question of a paper: of one sort or the other. */
  public record Question(SkillGame.Question skill, ReadingService.Question reading,
      String storyId, String typed) {
  }

  /** One marked question. */
  public record Marked(SkillGame.Marked skill, ReadingService.Marked reading, boolean right) {
  }

  /** A paper: its questions while it is being sat, the marks once it is over. */
  public record PaperView(String id, String title, boolean full, long secondsLeft,
      List<ReadingService.Text> stories, List<Question> questions, List<Marked> marks,
      int right, int total, int points) {
  }

  Overview overview(final Player player) {
    final Child child = sitter(player);
    final Paper open = open(child);
    return new Overview(Stream.of(Kind.values()).map(kind -> new Choice(kind, kind.title(),
        Length.of(kind, false), Length.of(kind, true))).toList(),
        open == null || late(open) ? null : open.kind().title(), results(child.id()));
  }

  /** What has been sat, the latest first. */
  List<Result> results(final String childId) {
    final Query query = Query.query(Criteria.where("childId").is(childId)
        .and("finishedAt").ne(null)).with(Sort.by(Sort.Direction.DESC, "finishedAt"))
        .limit(SHOWN);
    query.fields().exclude("asked.item.question", "asked.question");
    return mongo.find(query, Paper.class).stream().map(paper -> new Result(paper.id(),
        paper.kind().title(), paper.full(), paper.right(), paper.asked().size(), paper.day()))
        .toList();
  }

  PaperView start(final Player player, final Kind kind, final boolean full) {
    if (kind == null) {
      throw BrainwaveFamilyService.bad("Choose a paper");
    }
    play.starting(player);
    final Child child = sitter(player);
    final Paper open = open(child);
    if (open != null) {
      if (open.asked().stream().allMatch(asked -> asked.typed() == null)) {
        mongo.remove(WordLibrary.byId(open.id()), Paper.class);
      } else {
        finish(child, open);
      }
    }
    final Instant now = clock.instant();
    return view(mongo.insert(new Paper(UUID.randomUUID().toString(), child.familyId(),
        child.id(), kind, full, ask(child, kind, full), now,
        now.plus(Duration.ofMinutes(kind.minutes(full))), null, 0, 0,
        SchoolDay.today(clock).toString())));
  }

  private List<Asked> ask(final Child child, final Kind kind, final boolean full) {
    final int size = kind.questions(full);
    if (kind == Kind.READING) {
      return aboutStories(child, size / STORY_QUESTIONS);
    }
    final SkillGame game = kind == Kind.GRAMMAR ? grammar : maths;
    final List<Skill> skills = kind == Kind.GRAMMAR ? Skills.grammar(child.year())
        : Skills.maths(child.year()).stream()
            .filter(skill -> skill.tested() == (kind == Kind.ARITHMETIC)).toList();
    final List<Item> items = SkillPlanner.items(spread(skills, size), Map.of(), game.seen(child),
        1, random);
    // The arithmetic paper goes through the sums in order. The others jump about.
    if (kind != Kind.ARITHMETIC) {
      Collections.shuffle(items, random);
    }
    return items.stream().map(item -> new Asked(item, null, null, null)).toList();
  }

  /** So many skills, using every one before any is used again, in the order they are taught. */
  private List<Skill> spread(final List<Skill> skills, final int size) {
    final List<Skill> chosen = new ArrayList<>();
    while (chosen.size() < size) {
      final List<Skill> mixed = new ArrayList<>(skills);
      Collections.shuffle(mixed, random);
      chosen.addAll(mixed.subList(0, Math.min(size - chosen.size(), mixed.size())));
    }
    chosen.sort(Comparator.comparingInt(skills::indexOf));
    return chosen;
  }

  private List<Asked> aboutStories(final Child child, final int count) {
    final Map<String, StoryPlanner.Past> past = StoryPlanner.past(shelf.firstGoes(child.id()));
    final List<Story> stories = shelf.forChild(child).stream()
        .sorted(Comparator.comparing(story -> past.containsKey(story.id())
            ? past.get(story.id()).lastRead() : Instant.MIN)).limit(count).toList();
    if (stories.size() < count) {
      throw new ResponseStatusException(HttpStatus.CONFLICT,
          "The stories are still being checked.");
    }
    return stories.stream().flatMap(story -> story.asked().stream().limit(STORY_QUESTIONS)
        .map(question -> new Asked(null, story.id(), reading.mixed(question), null))).toList();
  }

  /** The paper being sat, marked if its time ran out meanwhile, or null when there is none. */
  PaperView current(final Player player) {
    final Child child = sitter(player);
    final Paper open = open(child);
    return open == null ? null : view(late(open) ? finish(child, open) : open);
  }

  /** One that has been sat, to look back on. */
  PaperView past(final Player player, final String id) {
    final Paper paper = mongo.findById(id, Paper.class);
    if (paper == null || !paper.childId().equals(player.childId())
        || paper.finishedAt() == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "There is no such paper");
    }
    return view(paper);
  }

  /** Keeps an answer, which can be changed until the end. Blank takes it back. */
  void answer(final Player player, final String id, final int position, final String typed) {
    final Paper open = open(sitter(player));
    if (open == null || !open.id().equals(id) || position < 0
        || position >= open.asked().size()
        || clock.instant().isAfter(open.endsAt().plus(GRACE))) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "Time’s up");
    }
    if (typed != null && typed.length() > MAX_TYPED) {
      throw BrainwaveFamilyService.bad("That is too long an answer");
    }
    mongo.updateFirst(Query.query(Criteria.where("_id").is(id).and("finishedAt").is(null)),
        new Update().set("asked." + position + ".typed",
            typed == null || typed.isBlank() ? null : typed), Paper.class);
  }

  /** Hands the paper in. Doing it twice marks it once. */
  PaperView finish(final Player player, final String id) {
    final Child child = sitter(player);
    final Paper open = open(child);
    return open == null || !open.id().equals(id) ? past(player, id) : view(finish(child, open));
  }

  private Paper finish(final Child child, final Paper paper) {
    int right = 0;
    int points = 0;
    for (int position = 0; position < paper.asked().size(); position++) {
      final Asked asked = paper.asked().get(position);
      if (asked.item() != null) {
        final SkillAttempt counted = (paper.kind() == Kind.GRAMMAR ? grammar : maths)
            .count(child, paper.id(), position, asked.item(), asked.typed());
        right += counted.right() ? 1 : 0;
        points += counted.points();
      } else {
        final ReadingAttempt counted = reading.count(child, paper.id(), position,
            asked.storyId(), asked.question(), asked.typed());
        right += counted.right() ? 1 : 0;
        points += counted.points();
      }
    }
    mongo.updateFirst(Query.query(Criteria.where("_id").is(paper.id()).and("finishedAt").is(null)),
        new Update().set("finishedAt", clock.instant()).set("right", right).set("points", points),
        Paper.class);
    return mongo.findById(paper.id(), Paper.class);
  }

  private Child sitter(final Player player) {
    final Child child = play.child(player);
    if (child.year() != YEAR) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "These papers are for Year 6");
    }
    return child;
  }

  private Paper open(final Child child) {
    return mongo.findOne(Query.query(Criteria.where("childId").is(child.id())
        .and("finishedAt").is(null)).with(Sort.by(Sort.Direction.DESC, "startedAt")),
        Paper.class);
  }

  private boolean late(final Paper paper) {
    return !clock.instant().isBefore(paper.endsAt());
  }

  private PaperView view(final Paper paper) {
    final List<Asked> asked = paper.asked();
    final List<ReadingService.Text> stories = asked.stream().map(Asked::storyId)
        .filter(Objects::nonNull).distinct().map(reading::text).toList();
    final boolean over = paper.finishedAt() != null;
    return new PaperView(paper.id(), paper.kind().title(), paper.full(),
        over ? 0 : Math.max(0, Duration.between(clock.instant(), paper.endsAt()).toSeconds()),
        stories, over ? List.of() : IntStream.range(0, asked.size())
            .mapToObj(position -> question(position, asked.get(position))).toList(),
        over ? marks(paper) : List.of(), paper.right(), asked.size(), paper.points());
  }

  private static Question question(final int position, final Asked asked) {
    return asked.item() == null
        ? new Question(null, ReadingService.Question.first(position, asked.question()),
            asked.storyId(), asked.typed())
        : new Question(SkillGame.Question.of(position, 1, false, asked.item()), null, null,
            asked.typed());
  }

  private List<Marked> marks(final Paper paper) {
    final List<Marked> marks = new ArrayList<>();
    for (final Asked asked : paper.asked()) {
      if (asked.item() == null) {
        final ReadingService.Marked mark =
            reading.marked(asked.storyId(), asked.question(), asked.typed());
        marks.add(new Marked(null, mark, mark.right()));
      } else {
        final SkillGame.Marked mark = SkillGame.marked(asked.item(), asked.typed());
        marks.add(new Marked(mark, null, mark.right()));
      }
    }
    return marks;
  }
}
