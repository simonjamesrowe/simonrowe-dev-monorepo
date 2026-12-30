package com.simonrowe.brainwave;

import com.simonrowe.brainwave.Word.Source;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

/** Every word the game holds, and which of them suit which child. */
@Service
public class WordLibrary {

  /** A set of school words is "this week's" for this many days after it is added. */
  private static final int SET_DAYS = 8;
  /** Fewer words than this do not make a round. */
  private static final int FEWEST_WORDS = 5;

  private final MongoTemplate mongo;
  private final WordBook book;
  private final Clock clock;

  public WordLibrary(final BrainwaveMongo mongo, final WordBook book, final Clock clock) {
    this.mongo = mongo.template();
    this.book = book;
    this.clock = clock;
  }

  /** Loads the statutory lists, adding only words not already held. */
  public static void seed(final MongoTemplate mongo, final WordBook book, final Instant now) {
    final Set<String> held = new HashSet<>(mongo.findDistinct(new Query(), "_id", Word.class,
        String.class));
    final List<Word> missing = new ArrayList<>();
    for (final WordBook.ListedWord listed : book.statutory()) {
      final String id = WordBook.normalise(listed.text());
      if (held.add(id)) {
        missing.add(new Word(id, listed.text(), Source.STATUTORY, listed.band(),
            "list-" + listed.band(), listed.position(), book.level(id), listed.tricky(),
            listed.sentence(), null, null, 0, now));
      }
    }
    if (!missing.isEmpty()) {
      mongo.insertAll(missing);
    }
  }

  static Query byId(final String id) {
    return Query.query(Criteria.where("_id").is(id));
  }

  Optional<Word> find(final String id) {
    return Optional.ofNullable(mongo.findById(id, Word.class));
  }

  Map<String, Word> byIds(final Collection<String> ids) {
    final Map<String, Word> found = new LinkedHashMap<>();
    mongo.find(Query.query(Criteria.where("_id").in(ids)), Word.class)
        .forEach(word -> found.put(word.id(), word));
    return found;
  }

  /** The child's latest school words, if they were added within the last week or so. */
  Optional<WordSet> currentSet(final String childId) {
    final WordSet latest = mongo.findOne(Query.query(Criteria.where("childId").is(childId))
        .with(Sort.by(Sort.Direction.DESC, "addedAt")), WordSet.class);
    return Optional.ofNullable(latest).filter(set -> set.addedOn()
        .compareTo(SchoolDay.today(clock).minusDays(SET_DAYS).toString()) > 0);
  }

  /**
   * Saves this week's words for a child. A second set on the same day replaces the first, which
   * is how a mistake is put right.
   */
  WordSet addSet(final Child child, final List<String> texts) {
    final Map<String, String> words = new LinkedHashMap<>();
    texts.forEach(text -> words.putIfAbsent(WordBook.normalise(text), text.strip()));
    words.forEach((id, text) -> addSchoolWord(id, text, child.band()));
    final String today = SchoolDay.today(clock).toString();
    return mongo.save(new WordSet(child.id() + ":" + today, child.familyId(), child.id(),
        List.copyOf(words.keySet()), today, clock.instant()));
  }

  private void addSchoolWord(final String id, final String text, final String band) {
    final Word held = mongo.findById(id, Word.class);
    if (held == null) {
      final Optional<SpellingPattern> pattern = book.patternOf(id, band);
      final String tricky = pattern.flatMap(found -> found.lettersIn(id)).orElse(null);
      mongo.insert(new Word(id, text, Source.SCHOOL, band, pattern.map(SpellingPattern::key)
          .orElse("school"), 0, book.level(id), tricky, null, null, null, 0, clock.instant()));
    } else if (held.source() == Source.EXTRA || held.source() == Source.LEFT_OUT) {
      // The school has set it, so it no longer waits on anyone's opinion of it.
      mongo.updateFirst(byId(id), new Update().set("source", Source.SCHOOL).set("failures", 0),
          Word.class);
    }
  }

  /** Some words that go together: a spelling pattern, or the list the curriculum names. */
  record Pattern(String key, String name, List<String> words) {
  }

  /** The patterns in a child's own years with enough words ready to practise, list first. */
  List<Pattern> patterns(final Child child) {
    final Map<String, List<String>> ready = mongo.find(Query.query(Criteria.where("band")
        .is(child.band()).and("source").ne(Source.LEFT_OUT)), Word.class).stream()
        .filter(Word::playable).collect(Collectors.groupingBy(Word::pattern,
            Collectors.mapping(Word::id, Collectors.toList())));
    final List<Pattern> patterns = new ArrayList<>();
    final String listed = "list-" + child.band();
    patterns.add(new Pattern(listed, "The national word list for Years %s".formatted(
        child.band().replace("-", " and ")), ready.getOrDefault(listed, List.of())));
    book.patterns(child.band()).forEach(pattern -> patterns.add(new Pattern(pattern.key(),
        "Words with " + pattern.label(), ready.getOrDefault(pattern.key(), List.of()))));
    return patterns.stream().filter(pattern -> pattern.words().size() >= FEWEST_WORDS).toList();
  }

  /** The bands a child works through: their own, then for Years 5 and 6 the one below. */
  static List<String> bands(final Child child) {
    return child.band().equals(WordBook.UPPER)
        ? List.of(WordBook.UPPER, WordBook.LOWER) : List.of(WordBook.LOWER);
  }

  /** What a round is chosen from. */
  RoundPlanner.Known known(final Child child) {
    final List<String> bands = bands(child);
    final List<String> school = currentSet(child.id()).map(WordSet::words).orElse(List.of());
    final Set<String> weekPatterns = new HashSet<>();
    byIds(school).values().forEach(word -> weekPatterns.add(word.pattern()));
    final List<Word> words = mongo.find(Query.query(Criteria.where("band").in(bands)
        .and("source").in(Source.STATUTORY, Source.EXTRA)), Word.class);
    final Comparator<Word> ownYearsFirst =
        Comparator.comparingInt(word -> bands.indexOf(word.band()));
    final List<String> statutory = words.stream()
        .filter(word -> word.source() == Source.STATUTORY)
        .sorted(ownYearsFirst.thenComparingInt(Word::position)).map(Word::id).toList();
    final List<String> extras = words.stream()
        .filter(word -> word.source() == Source.EXTRA && word.playable())
        .sorted(Comparator.<Word>comparingInt(word -> weekPatterns.contains(word.pattern()) ? 0 : 1)
            .thenComparing(ownYearsFirst).thenComparingInt(Word::level)
            .thenComparing(Word::createdAt).thenComparing(Word::id))
        .map(Word::id).toList();
    return new RoundPlanner.Known(SchoolDay.today(clock), school, statutory, extras,
        stickers(child.id(), words));
  }

  /** The same, but only the words with one spelling pattern. */
  RoundPlanner.Known known(final Child child, final String pattern) {
    final RoundPlanner.Known all = known(child);
    final Set<String> wanted = Set.copyOf(mongo.findDistinct(
        Query.query(Criteria.where("pattern").is(pattern)), "_id", Word.class, String.class));
    final Map<String, Sticker> stickers = new LinkedHashMap<>(all.stickers());
    stickers.keySet().retainAll(wanted);
    return new RoundPlanner.Known(all.today(), only(all.school(), wanted),
        only(all.statutory(), wanted), only(all.extras(), wanted), stickers);
  }

  private static List<String> only(final List<String> words, final Set<String> wanted) {
    return words.stream().filter(wanted::contains).toList();
  }

  /** The child's stickers, leaving out extra words that cannot be played for now. */
  private Map<String, Sticker> stickers(final String childId, final List<Word> words) {
    final Set<String> waiting = new HashSet<>();
    words.stream().filter(word -> !word.playable()).forEach(word -> waiting.add(word.id()));
    final Map<String, Sticker> stickers = new LinkedHashMap<>();
    stickersOf(childId).stream().filter(sticker -> !waiting.contains(sticker.wordId()))
        .forEach(sticker -> stickers.put(sticker.wordId(), sticker));
    return stickers;
  }

  List<Sticker> stickersOf(final String childId) {
    return mongo.find(Query.query(Criteria.where("childId").is(childId)), Sticker.class);
  }

  /** Words a grown-up may like to hear: this week's first, then any with something wrong. */
  List<Word> toHear(final String familyId) {
    final List<String> school = new ArrayList<>();
    mongo.find(Query.query(Criteria.where("familyId").is(familyId)), Child.class)
        .forEach(child -> currentSet(child.id()).ifPresent(set -> school.addAll(set.words())));
    final Map<String, Word> found = new LinkedHashMap<>();
    final Map<String, Word> held = byIds(school);
    school.stream().filter(held::containsKey).forEach(id -> found.put(id, held.get(id)));
    mongo.find(Query.query(Criteria.where("problem").ne(null)
        .and("source").ne(Source.LEFT_OUT)).with(Sort.by("_id")), Word.class)
        .forEach(word -> found.putIfAbsent(word.id(), word));
    return List.copyOf(found.values());
  }

  void setProblem(final String id, final String problem) {
    mongo.updateFirst(byId(id), new Update().set("problem", problem), Word.class);
  }

  /** Takes an extra word out of the game for good, and remembers not to offer it again. */
  void leaveOut(final String id) {
    mongo.updateFirst(byId(id), new Update().set("source", Source.LEFT_OUT), Word.class);
  }

  /** Gives a word a new sentence, which is recorded again on the worker's next pass. */
  void setSentence(final String id, final String sentence) {
    mongo.updateFirst(byId(id), new Update().set("sentence", sentence).set("clip", null)
        .set("problem", null).set("failures", 0), Word.class);
  }
}
