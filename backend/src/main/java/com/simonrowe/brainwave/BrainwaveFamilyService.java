package com.simonrowe.brainwave;

import com.simonrowe.brainwave.Helpers.FeedbackView;
import com.simonrowe.brainwave.Helpers.HelperView;
import com.simonrowe.brainwave.skills.Skill;
import java.time.Clock;
import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** What a grown-up sees and sets for their own family. */
@Service
public class BrainwaveFamilyService {

  static final Set<String> MASCOTS = Set.of("fox", "owl", "hare", "frog", "badger", "robin");
  private static final int MAX_CHILDREN = 6;
  private static final int MAX_NICKNAME = 20;
  private static final int MAX_LABEL = 40;
  /** How far back the list of what went wrong looks. */
  private static final int MISTAKE_DAYS = 28;
  private static final int MAX_MISTAKES = 60;

  private final MongoTemplate mongo;
  private final WordLibrary words;
  private final PlaySessions sessions;
  private final VoiceAllowance allowance;
  private final WordVoice voice;
  private final BrainwaveProperties properties;
  private final MathsGame maths;
  private final GrammarGame grammar;
  private final ReadingService reading;
  private final StoryShelf shelf;
  private final PaperService papers;
  private final Trials trials;
  private final Helpers helpers;
  private final Clock clock;

  public BrainwaveFamilyService(final BrainwaveMongo mongo, final WordLibrary words,
      final PlaySessions sessions, final VoiceAllowance allowance, final WordVoice voice,
      final BrainwaveProperties properties, final MathsGame maths,
      final GrammarGame grammar, final ReadingService reading, final StoryShelf shelf,
      final PaperService papers, final Trials trials, final Helpers helpers,
      final Clock clock) {
    this.mongo = mongo.template();
    this.words = words;
    this.sessions = sessions;
    this.allowance = allowance;
    this.voice = voice;
    this.properties = properties;
    this.maths = maths;
    this.grammar = grammar;
    this.reading = reading;
    this.shelf = shelf;
    this.papers = papers;
    this.trials = trials;
    this.helpers = helpers;
    this.clock = clock;
  }

  /**
   * A child as the grown-up set them up, with this week's school words.
   *
   * @param choosing whether the child still has to choose their secret pictures
   * @param storyWeeks how many weeks of new stories they have left
   * @param stopsAt when the game stops each evening, or null
   * @param topic what they have been asked to practise next, or null
   */
  public record ChildView(String id, String nickname, String mascot, int year, DayOfWeek scanDay,
      List<WordView> words, String wordsAddedOn, boolean choosing, int storyWeeks,
      String stopsAt, Child.Topic topic) {
  }

  /** A laptop that is set up. */
  public record DeviceView(String id, String label, String addedOn) {
  }

  /** What only the owner sees: where reminders go, and the other grown-ups and their feedback. */
  public record Owned(String reminderEmail, String name, List<HelperView> helpers,
      List<FeedbackView> feedback) {
  }

  /**
   * The family page.
   *
   * @param owned null for a helper
   */
  public record FamilyView(Owned owned, List<ChildView> children,
      List<DeviceView> devices, boolean voiceReady, long voiceCharacters,
      long voiceLimit) {
  }

  /** A word for a grown-up to hear and correct. */
  public record WordView(String id, String text, Word.Source source, String sentence, String clip,
      String problem) {

    static WordView of(final Word word) {
      return new WordView(word.id(), word.text(), word.source(), word.sentence(),
          word.clip() == null ? null : word.clip().file(), word.problem());
    }
  }

  /** What a child typed instead of the word. */
  public record Mistake(String word, String typed, String day, boolean rightSince) {
  }

  /** One day's practice. */
  public record DayPlayed(String day, int answers, int right, int points) {
  }

  /** How a child is getting on with maths, or with grammar. */
  public record CourseView(SkillGame.Overview skills, List<SkillGame.Mistake> mistakes) {
    static CourseView of(final SkillGame.Report report) {
      return new CourseView(report.overview(), report.mistakes());
    }
  }

  /** How a child is getting on with reading. */
  public record ReadingView(int read, int finished, int weeksLeft,
      List<ReadingService.SkillView> skills, List<ReadingService.Mistake> mistakes) {
  }

  /** How a child is getting on. The days cover every subject together. */
  public record Progress(int need, int got, int shiny, List<DayPlayed> days,
      List<Mistake> mistakes, CourseView maths, CourseView grammar, ReadingView reading,
      List<PaperService.Result> papers) {
  }

  /** One spelling pattern: how many of its words the child has met, and how many they know. */
  public record PatternView(String key, String name, int met, int got) {
  }

  /** Everything in the curriculum for the child's years, met or not. */
  public record Curriculum(List<PatternView> spelling, SkillGame.Overview maths,
      SkillGame.Overview grammar, List<ReadingService.SkillView> reading) {
  }

  /** A child's details. The child chooses their own secret pictures, the first time they play. */
  public record ChildDetails(String nickname, String mascot, int year, DayOfWeek scanDay,
      String stopsAt) {
  }

  /** The family page. A helper is not shown the owner's address or the other grown-ups. */
  FamilyView view(final GrownUp grownUp) {
    final Family family = mongo.findById(grownUp.familyId(), Family.class);
    final List<ChildView> children = childrenOf(family.id()).stream().map(child -> {
      final WordSet set = words.currentSet(child.id()).orElse(null);
      final Map<String, Word> held = set == null ? Map.of() : words.byIds(set.words());
      return new ChildView(child.id(), child.nickname(), child.mascot(), child.year(),
          child.scanDay(), set == null ? List.of() : set.words().stream()
              .filter(held::containsKey).map(id -> WordView.of(held.get(id))).toList(),
          set == null ? null : set.addedOn(), child.choosing(), shelf.weeksLeft(child),
          child.stopsAt(), child.topic());
    }).toList();
    final List<DeviceView> devices = sessions.devices(family.id()).stream()
        .map(device -> new DeviceView(device.sessionId(), device.label(),
            device.createdAt().atZone(SchoolDay.LONDON).toLocalDate().toString())).toList();
    final Owned owned = grownUp.owner() ? new Owned(family.reminderEmail(), family.ownerName(),
        helpers.of(family.id()), helpers.feedback(family.id())) : null;
    return new FamilyView(owned, children, devices,
        voice.configured(), allowance.charactersThisMonth(clock.instant()),
        properties.monthlyVoiceCharacters());
  }

  void setReminderEmail(final String familyId, final String email) {
    final String cleaned = email == null || email.isBlank() ? null : address(email);
    mongo.updateFirst(WordLibrary.byId(familyId),
        new Update().set("reminderEmail", cleaned), Family.class);
  }

  String addChild(final String familyId, final ChildDetails details) {
    if (childrenOf(familyId).size() >= MAX_CHILDREN) {
      throw bad("That is as many children as one family can have");
    }
    check(details);
    final Child child = new Child(UUID.randomUUID().toString(), familyId,
        details.nickname().strip(), details.mascot(), details.year(),
        null, scanDay(details), clock.instant(), stopsAt(details), null);
    mongo.insert(child);
    return child.id();
  }

  void changeChild(final String familyId, final String childId, final ChildDetails details) {
    final Child held = child(familyId, childId);
    check(details);
    // Only these fields, so pictures the child chooses at the same moment are not written over.
    final Update update = new Update().set("nickname", details.nickname().strip())
        .set("mascot", details.mascot()).set("year", details.year())
        .set("scanDay", scanDay(details)).set("stopsAt", stopsAt(details));
    if (held.year() != details.year()) {
      update.unset("topic"); // It may not be in the new year's curriculum.
    }
    mongo.updateFirst(WordLibrary.byId(held.id()), update, Child.class);
  }

  /** Forgets the child's secret pictures, so they choose new ones the next time they play. */
  void forgetPictures(final String familyId, final String childId) {
    mongo.updateFirst(WordLibrary.byId(child(familyId, childId).id()),
        new Update().unset("pictureHash"), Child.class);
  }

  void removeChild(final String familyId, final String childId) {
    final Child child = child(familyId, childId);
    trials.endAll(childrenOf(familyId));
    ChildRecords.remove(mongo, child.id(), clock.instant());
  }

  /** Asks a child to practise one thing next, or lets it go when there is no subject. */
  void setTopic(final String familyId, final String childId, final Subject of, final String key) {
    final Child child = child(familyId, childId);
    final Update update = of == null ? new Update().unset("topic")
        : new Update().set("topic", new Child.Topic(of, key, topicName(child, of, key)));
    mongo.updateFirst(WordLibrary.byId(child.id()), update, Child.class);
  }

  private String topicName(final Child child, final Subject of, final String key) {
    final Optional<String> name = switch (of) {
      case MATHS, GRAMMAR -> Course.valueOf(of.name()).skills(child.year()).stream()
          .filter(skill -> skill.key().equals(key)).map(Skill::name).findFirst();
      case SPELLING -> words.patterns(child).stream()
          .filter(pattern -> pattern.key().equals(key)).map(WordLibrary.Pattern::name)
          .findFirst();
      case READING -> Optional.<String>empty();
    };
    return name.orElseThrow(() -> bad("That can’t be chosen for this child"));
  }

  Curriculum curriculum(final String familyId, final String childId) {
    final Child child = child(familyId, childId);
    final Map<String, Sticker> stickers = words.stickersOf(child.id()).stream()
        .collect(Collectors.toMap(Sticker::wordId, sticker -> sticker));
    final List<PatternView> spelling = words.patterns(child).stream().map(pattern -> {
      final List<Sticker> met = pattern.words().stream().map(stickers::get)
          .filter(Objects::nonNull).toList();
      return new PatternView(pattern.key(), pattern.name(), met.size(), (int) met.stream()
          .filter(sticker -> sticker.state() != Sticker.State.NEED).count());
    }).toList();
    return new Curriculum(spelling, maths.overview(child), grammar.overview(child),
        reading.kinds(child));
  }

  /** The child, only if they belong to this family. */
  Child child(final String familyId, final String childId) {
    final Child child = mongo.findById(childId, Child.class);
    if (child == null || !child.familyId().equals(familyId)) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No such child");
    }
    return child;
  }

  void addWords(final String familyId, final String childId, final List<String> texts) {
    final Child child = child(familyId, childId);
    if (texts == null || texts.isEmpty() || texts.size() > WordSheetReader.MAX_WORDS) {
      throw bad("Add between 1 and " + WordSheetReader.MAX_WORDS + " words");
    }
    for (final String text : texts) {
      if (!WordBook.spellable(WordBook.normalise(text))) {
        throw bad("\"%s\" is not a word that can be spelt out".formatted(text));
      }
    }
    words.addSet(child, texts);
  }

  Progress progress(final String familyId, final String childId) {
    final Child child = child(familyId, childId);
    final Map<String, Sticker> stickers = words.stickersOf(child.id()).stream()
        .collect(Collectors.toMap(Sticker::wordId, sticker -> sticker));
    final String from = SchoolDay.today(clock).minusDays(MISTAKE_DAYS).toString();
    final List<Attempt> attempts = mongo.find(Query.query(Criteria.where("childId")
        .is(child.id()).and("day").gt(from)).with(Sort.by(Sort.Direction.DESC, "at")),
        Attempt.class);
    final SkillGame.Report sums = maths.report(child, from);
    final SkillGame.Report sentences = grammar.report(child, from);
    final ReadingService.Report stories = reading.report(child, from);
    final Map<String, List<Boolean>> days = new TreeMap<>();
    attempts.stream().filter(found -> found.go() == 1).forEach(found ->
        days.computeIfAbsent(found.day(), day -> new ArrayList<>()).add(found.right()));
    sums.firstGoes().forEach(found ->
        days.computeIfAbsent(found.day(), day -> new ArrayList<>()).add(found.right()));
    sentences.firstGoes().forEach(found ->
        days.computeIfAbsent(found.day(), day -> new ArrayList<>()).add(found.right()));
    stories.firstGoes().forEach(found ->
        days.computeIfAbsent(found.day(), day -> new ArrayList<>()).add(found.right()));
    final List<PointsEntry> earned = mongo.find(Query.query(Criteria.where("childId")
        .is(child.id()).and("day").gt(from)), PointsEntry.class);
    final List<DayPlayed> played = new ArrayList<>();
    days.forEach((day, answers) -> played.addFirst(new DayPlayed(day, answers.size(),
        (int) answers.stream().filter(right -> right).count(), earned.stream()
        .filter(entry -> entry.day().equals(day)).mapToInt(PointsEntry::points).sum())));
    final List<Attempt> wrong = attempts.stream()
        .filter(found -> found.go() == 1 && !found.right()).limit(MAX_MISTAKES).toList();
    final Map<String, Word> held =
        words.byIds(wrong.stream().map(Attempt::wordId).distinct().toList());
    final List<Mistake> mistakes = wrong.stream().map(found -> {
      final Sticker sticker = stickers.get(found.wordId());
      return new Mistake(held.get(found.wordId()).text(), found.typed(), found.day(),
          sticker != null && sticker.lastRightOn() != null
              && sticker.lastRightOn().compareTo(found.day()) > 0);
    }).toList();
    return new Progress(count(stickers, Sticker.State.NEED), count(stickers, Sticker.State.GOT),
        count(stickers, Sticker.State.SHINY), played, mistakes,
        CourseView.of(sums), CourseView.of(sentences),
        new ReadingView(stories.read(), stories.finished(), stories.weeksLeft(),
            stories.skills(), stories.mistakes()), papers.results(child.id()));
  }

  private static int count(final Map<String, Sticker> stickers, final Sticker.State state) {
    return (int) stickers.values().stream().filter(sticker -> sticker.state() == state).count();
  }

  List<Child> childrenOf(final String familyId) {
    return mongo.find(Query.query(Criteria.where("familyId").is(familyId)), Child.class)
        .stream().sorted(Comparator.comparing(Child::createdAt)).toList();
  }

  private static void check(final ChildDetails details) {
    if (details.nickname() == null || details.nickname().isBlank()
        || details.nickname().strip().length() > MAX_NICKNAME) {
      throw bad("Give a nickname of up to " + MAX_NICKNAME + " letters");
    }
    if (!MASCOTS.contains(String.valueOf(details.mascot()))) {
      throw bad("Pick an animal");
    }
    if (details.year() < 3 || details.year() > 6) {
      throw bad("This game covers Years 3 to 6");
    }
  }

  /** From after school until late evening, so a slip cannot shut the game all day. */
  private static String stopsAt(final ChildDetails details) {
    if (details.stopsAt() == null || details.stopsAt().isBlank()) {
      return null;
    }
    if (!details.stopsAt().matches("(1[6-9]|2[0-2]):[0-5]\\d")) {
      throw bad("Choose a finishing time between 4 in the afternoon and 11 at night");
    }
    return details.stopsAt();
  }

  /** The school gives words out on Mondays in Year 6 and by Friday lower down the school. */
  private static DayOfWeek scanDay(final ChildDetails details) {
    if (details.scanDay() != null) {
      return details.scanDay();
    }
    return details.year() == 6 ? DayOfWeek.MONDAY : DayOfWeek.FRIDAY;
  }

  static String label(final String label) {
    if (label == null || label.isBlank() || label.strip().length() > MAX_LABEL) {
      throw bad("Give the laptop a name of up to " + MAX_LABEL + " letters");
    }
    return label.strip();
  }

  static String address(final String email) {
    if (email == null || !email.strip().matches("[^@\\s]{1,64}+@[^@\\s]{1,190}+")) {
      throw bad("That is not an email address");
    }
    return email.strip();
  }

  static ResponseStatusException bad(final String message) {
    return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
  }
}
