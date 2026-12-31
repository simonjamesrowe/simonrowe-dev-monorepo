package com.simonrowe.brainwave;

import com.simonrowe.brainwave.Praises.SentPraise;
import com.simonrowe.brainwave.skills.Skills;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.bson.Document;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

/**
 * How the linked children are getting on, put into words for CoParent. Children are named here
 * only by their CoParent ids, and CoParent has already checked that whoever is asking may see
 * them: nothing in this class knows who that is.
 */
@Service
public class LearningReports {

  private static final DateTimeFormatter DAY =
      DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.UK);
  private static final int DAYS = 7;
  /** Fewer answers than this say nothing about a skill. */
  private static final int ENOUGH = 3;
  private static final double GOING_WELL = 0.8;
  private static final double TRICKY = 0.6;
  /** How long after the day they were due the school words are still asked for. */
  private static final int CHASE_DAYS = 2;
  private static final int MAX_MISSED = 12;

  private final MongoTemplate mongo;
  private final BrainwaveProperties properties;
  private final BrainwaveFamilyService families;
  private final WordLibrary words;
  private final MathsGame maths;
  private final GrammarGame grammar;
  private final StoryShelf shelf;
  private final PaperService papers;
  private final Praises praises;
  private final GrownUps grownUps;
  private final Clock clock;

  public LearningReports(final BrainwaveMongo mongo, final BrainwaveProperties properties,
      final BrainwaveFamilyService families, final WordLibrary words, final MathsGame maths,
      final GrammarGame grammar, final StoryShelf shelf, final PaperService papers,
      final Praises praises, final GrownUps grownUps, final Clock clock) {
    this.mongo = mongo.template();
    this.properties = properties;
    this.families = families;
    this.words = words;
    this.maths = maths;
    this.grammar = grammar;
    this.shelf = shelf;
    this.papers = papers;
    this.praises = praises;
    this.grownUps = grownUps;
    this.clock = clock;
  }

  /**
   * One child's week so far, which starts on Monday.
   *
   * @param nickname what they are called in the game
   * @param days whether they played on each day, Monday first
   * @param lines a sentence or two for each line, with {@code **} around what matters most
   * @param wordsDue the day this week's school words were due, while nobody has added them and
   *     it is worth asking, or null
   * @param wordsNext the next day the school gives words out
   */
  public record Week(String nickname, List<Boolean> days, List<String> lines, LocalDate wordsDue,
      LocalDate wordsNext) {

    public boolean played() {
      return days.contains(true);
    }
  }

  /** How much of a subject they know, out of how much there is in their years. */
  public record Known(String subject, int got, int total, String of) {
  }

  /** Something they got wrong and have not got right since. */
  public record Missed(String question, String put, String answer) {
  }

  /** Everything the learning page shows about one child. */
  public record Detail(Week week, List<Known> known, List<Missed> missed,
      List<PaperService.Result> papers) {
  }

  /** The children linked to anybody in CoParent. */
  public Set<String> linked() {
    if (!properties.enabled()) {
      return Set.of();
    }
    return mongo.find(Query.query(Criteria.where("coparentChildId").ne(null)), Child.class)
        .stream().map(Child::coparentChildId).collect(Collectors.toSet());
  }

  /** The week of each of these CoParent children who is linked. */
  public Map<String, Week> weeks(final Collection<String> coparentChildIds) {
    return find(coparentChildIds).stream()
        .collect(Collectors.toMap(Child::coparentChildId, this::week));
  }

  /** Everything about one CoParent child, or empty when they are not linked. */
  public Optional<Detail> detail(final String coparentChildId) {
    return find(List.of(coparentChildId)).stream().findFirst().map(this::everything);
  }

  /** What they have been sent lately, or empty when they are not linked. */
  public Optional<List<SentPraise>> praise(final String coparentChildId) {
    return find(List.of(coparentChildId)).stream().findFirst().map(praises::sent);
  }

  /** Tells a CoParent child well done, and returns what they have been sent. */
  public Optional<List<SentPraise>> praise(final String coparentChildId, final String text,
      final String signed) {
    return find(List.of(coparentChildId)).stream().findFirst()
        .map(child -> praises.send(child, text, signed));
  }

  /**
   * Where the grown-ups' pages are, for somebody who can open them for at least one of these
   * children, or empty. It saves offering a link that would only refuse them.
   */
  public Optional<String> pagesFor(final Collection<String> coparentChildIds,
      final String subject, final String email) {
    return find(coparentChildIds).stream().map(Child::familyId).distinct()
        .anyMatch(family -> grownUps.opens(family, subject, email))
        ? Optional.of(properties.appUrl() + "/grown-ups") : Optional.empty();
  }

  private List<Child> find(final Collection<String> coparentChildIds) {
    return properties.enabled() ? mongo.find(Query.query(Criteria.where("coparentChildId")
        .in(coparentChildIds)), Child.class) : List.of();
  }

  /** One first go at anything. */
  private record Go(String day, boolean right) {
  }

  private Week week(final Child child) {
    final LocalDate today = SchoolDay.today(clock);
    final LocalDate monday = SchoolDay.weekOf(today);
    final String before = monday.minusDays(1).toString();
    final List<Attempt> spellings = mongo.find(Query.query(Criteria.where("childId")
        .is(child.id()).and("day").gt(before).and("go").is(1)), Attempt.class);
    final List<SkillAttempt> skills = Stream.of(maths, grammar)
        .flatMap(game -> game.report(child, before).firstGoes().stream()).toList();
    final List<ReadingAttempt> everRead = shelf.firstGoes(child.id());
    final List<Go> goes = Stream.of(
        spellings.stream().map(each -> new Go(each.day(), each.right())),
        skills.stream().map(each -> new Go(each.day(), each.right())),
        everRead.stream().filter(each -> each.day().compareTo(before) > 0)
            .map(each -> new Go(each.day(), each.right())))
        .flatMap(each -> each).toList();
    final Set<String> played = goes.stream().map(Go::day).collect(Collectors.toSet());
    final List<Boolean> days = IntStream.range(0, DAYS)
        .mapToObj(day -> played.contains(monday.plusDays(day).toString())).toList();
    return new Week(child.nickname(), days, goes.isEmpty() ? notYet(child)
        : lines(child, before, goes, spellings, skills, everRead), wordsDue(child, today),
        today.plusDays(1).with(TemporalAdjusters.nextOrSame(child.scanDay())));
  }

  private List<String> lines(final Child child, final String before, final List<Go> goes,
      final List<Attempt> spellings, final List<SkillAttempt> skills,
      final List<ReadingAttempt> everRead) {
    final List<String> first = new ArrayList<>();
    first.add("%s, %d right first time.".formatted(count(goes.size(), "question", "questions"),
        goes.stream().filter(Go::right).count()));
    final int learnt = learnt(child, before, spellings);
    if (learnt > 0) {
      first.add("Knows **%s** than last week."
          .formatted(count(learnt, "more spelling", "more spellings")));
    }
    final List<String> second = new ArrayList<>();
    final Map<String, List<Boolean>> bySkill = new TreeMap<>();
    skills.forEach(each -> bySkill.computeIfAbsent(each.skill(), key -> new ArrayList<>())
        .add(each.right()));
    bySkill.values().removeIf(answers -> answers.size() < ENOUGH);
    bySkill.entrySet().stream().filter(each -> share(each) >= GOING_WELL)
        .max(Comparator.comparingInt(each -> each.getValue().size()))
        .ifPresent(best -> second.add("Going well: **%s**.".formatted(name(best))));
    bySkill.entrySet().stream().filter(each -> share(each) < TRICKY)
        .min(Comparator.comparingDouble(LearningReports::share))
        .ifPresent(worst -> second.add("Finding tricky: **%s**.".formatted(name(worst))));
    final Map<String, String> firstRead = new HashMap<>();
    everRead.forEach(each -> firstRead.merge(each.storyId(), each.day(),
        (one, other) -> one.compareTo(other) <= 0 ? one : other));
    final int stories =
        (int) firstRead.values().stream().filter(day -> day.compareTo(before) > 0).count();
    if (stories > 0) {
      second.add("Read %s.".formatted(count(stories, "story", "stories")));
    }
    final List<String> sat = papers.results(child.id()).stream()
        .filter(paper -> paper.day().compareTo(before) > 0)
        .map(paper -> "%d out of %d".formatted(paper.right(), paper.total())).toList();
    if (!sat.isEmpty()) {
      second.add("%s: %s.".formatted(count(sat.size(), "SATs practice paper",
          "SATs practice papers"), String.join(", ", sat)));
    }
    return Stream.of(first, second).filter(line -> !line.isEmpty())
        .map(line -> String.join(" ", line)).toList();
  }

  /** How many words were spelt right first go for the very first time since the day given. */
  private int learnt(final Child child, final String before, final List<Attempt> spellings) {
    final Set<String> right = spellings.stream().filter(Attempt::right).map(Attempt::wordId)
        .collect(Collectors.toCollection(HashSet::new));
    right.removeAll(mongo.findDistinct(Query.query(Criteria.where("childId").is(child.id())
        .and("go").is(1).and("right").is(true).and("day").lte(before).and("wordId").in(right)),
        "wordId", Attempt.class, String.class));
    return right.size();
  }

  private List<String> notYet(final Child child) {
    final Query newest = Query.query(Criteria.where("childId").is(child.id()))
        .with(Sort.by(Sort.Direction.DESC, "day")).limit(1);
    return List.of(Stream.of(Attempt.COLLECTION, ReadingAttempt.COLLECTION,
            Course.MATHS.attempts(), Course.GRAMMAR.attempts())
        .map(collection -> mongo.findOne(newest, Document.class, collection))
        .filter(Objects::nonNull).map(found -> found.getString("day"))
        .max(Comparator.naturalOrder())
        .map(day -> "Hasn’t played yet this week. Last played on %s."
            .formatted(DAY.format(LocalDate.parse(day)))).orElse("Hasn’t played yet."));
  }

  /** From the day before the words are due until a couple of days after, unless they are in. */
  private LocalDate wordsDue(final Child child, final LocalDate today) {
    final LocalDate due =
        today.plusDays(1).with(TemporalAdjusters.previousOrSame(child.scanDay()));
    return today.isAfter(due.plusDays(CHASE_DAYS))
        || mongo.exists(ScanReminder.addedFor(child, due), WordSet.class) ? null : due;
  }

  private Detail everything(final Child child) {
    final BrainwaveFamilyService.Progress progress =
        families.progress(child.familyId(), child.id());
    final Set<String> spellable = words.patterns(child).stream()
        .flatMap(pattern -> pattern.words().stream()).collect(Collectors.toSet());
    final int spelt = (int) words.stickersOf(child.id()).stream()
        .filter(sticker -> sticker.state() != Sticker.State.NEED
            && spellable.contains(sticker.wordId())).count();
    final SkillGame.Overview sums = progress.maths().skills();
    final SkillGame.Overview sentences = progress.grammar().skills();
    // A story they read may have been taken away since, so what they have read could be more.
    final int stories = shelf.forChild(child).size();
    return new Detail(week(child), List.of(
        new Known("Spelling", spelt, spellable.size(), "words"),
        new Known("Maths", sums.got(), sums.total(), "skills"),
        new Known("Grammar", sentences.got(), sentences.total(), "skills"),
        new Known("Reading", Math.min(progress.reading().read(), stories), stories, "stories")),
        missed(progress), progress.papers());
  }

  /** A question got wrong on a day. */
  private record On(String day, Missed missed) {
  }

  private static List<Missed> missed(final BrainwaveFamilyService.Progress progress) {
    final Stream<On> spellings = progress.mistakes().stream().filter(each -> !each.rightSince())
        .map(each -> new On(each.day(), new Missed("Spell “%s”".formatted(each.word()),
            each.typed(), each.word())));
    final Stream<On> skills = Stream.of(progress.maths(), progress.grammar())
        .flatMap(course -> course.mistakes().stream()).filter(each -> !each.rightSince())
        .map(each -> new On(each.day(), new Missed(each.question(), each.typed(),
            each.answer())));
    final Stream<On> stories = progress.reading().mistakes().stream()
        .filter(each -> !each.rightSince()).map(each -> new On(each.day(),
            new Missed("%s: %s".formatted(each.story(), each.question()), each.typed(),
                each.answer())));
    final Set<String> asked = new HashSet<>();
    return Stream.of(spellings, skills, stories).flatMap(each -> each)
        .sorted(Comparator.comparing(On::day).reversed()).map(On::missed)
        .filter(each -> asked.add(each.question())).limit(MAX_MISSED)
        .map(each -> new Missed(plain(each.question()), plain(each.put()),
            plain(each.answer()))).toList();
  }

  /** Fractions are kept as {@code {3/4}} for the game to stack; CoParent shows them typed. */
  private static String plain(final String text) {
    return text == null ? null : text.replace("{", "").replace("}", "");
  }

  private static double share(final Map.Entry<String, List<Boolean>> skill) {
    return (double) skill.getValue().stream().filter(right -> right).count()
        / skill.getValue().size();
  }

  private static String name(final Map.Entry<String, List<Boolean>> skill) {
    return Skills.named(skill.getKey()).name();
  }

  private static String count(final int number, final String one, final String many) {
    return "%d %s".formatted(number, number == 1 ? one : many);
  }
}
