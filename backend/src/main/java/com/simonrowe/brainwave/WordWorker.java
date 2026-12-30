package com.simonrowe.brainwave;

import com.simonrowe.brainwave.Story.Status;
import com.simonrowe.brainwave.StoryJudge.Verdict;
import com.simonrowe.brainwave.Word.Clip;
import com.simonrowe.brainwave.Word.Source;
import com.simonrowe.brainwave.WordWriter.Written;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Gets words and stories ready before they are needed: sentences for school words, recordings, new
 * extra words before any child runs out, and the check each story has to pass. One small piece of
 * work each time it runs, so a restart loses almost nothing and it never holds a thread for long.
 */
@Component
public class WordWorker {

  static final int MAX_FAILURES = 5;
  static final String NO_SENTENCE = "No sentence could be written for this. Write one.";
  static final String NO_RECORDING = "This could not be recorded.";
  /** Unseen extra words kept ready for each child: more than a keen child does in a day. */
  static final int KEEP_READY = 60;
  /** Unread stories kept ready for each child: two weeks of new ones. */
  static final int KEEP_UNREAD = 2 * StoryPlanner.NEW_A_WEEK;
  static final int STORIES_A_DAY = 3;
  private static final int NEW_WORDS = 25;
  private static final int CLIPS_A_RUN = 5;
  private static final Duration FIRST_REST = Duration.ofMinutes(5);
  private static final Duration LONGEST_REST = Duration.ofHours(3);
  private static final Logger LOG = LoggerFactory.getLogger(WordWorker.class);

  private final MongoTemplate mongo;
  private final WordLibrary words;
  private final WordBook book;
  private final WordWriter writer;
  private final WordVoice voice;
  private final StoryJudge judge;
  private final StoryWriter storyWriter;
  private final BrainwaveProperties properties;
  private final Clock clock;
  private final Rest writing = new Rest("writing sentences");
  private final Rest speaking = new Rest("recording");
  private final Rest checking = new Rest("checking stories");
  private final Rest storytelling = new Rest("writing stories");

  public WordWorker(final BrainwaveMongo mongo, final WordLibrary words, final WordBook book,
      final WordWriter writer, final WordVoice voice, final StoryJudge judge,
      final StoryWriter storyWriter, final BrainwaveProperties properties, final Clock clock) {
    this.mongo = mongo.template();
    this.words = words;
    this.book = book;
    this.writer = writer;
    this.voice = voice;
    this.judge = judge;
    this.storyWriter = storyWriter;
    this.properties = properties;
    this.clock = clock;
  }

  @Scheduled(initialDelayString = "${brainwave.worker-initial-delay:60s}",
      fixedDelayString = "${brainwave.worker-delay:20s}")
  void scheduled() {
    if (properties.enabled() && properties.workerEnabled()) {
      run();
    }
  }

  /** Does the most pressing piece of work and says whether there was any. */
  boolean run() {
    return attempt(writing, this::writeSchoolSentences)
        || attempt(checking, this::checkStory)
        || attempt(speaking, this::recordClips)
        || attempt(storytelling, this::writeStory)
        || attempt(writing, this::addExtraWords);
  }

  /**
   * Does one kind of work, unless what it depends on failed a moment ago. Writing, checking and
   * recording rest separately, so words that already have a sentence are still recorded while the
   * model is down. Each rest in a row is longer, so a word's few tries are not all spent on one
   * outage.
   */
  private boolean attempt(final Rest rest, final BooleanSupplier work) {
    if (clock.instant().isBefore(rest.until)) {
      return false;
    }
    try {
      final boolean worked = work.getAsBoolean();
      if (worked) {
        rest.next = FIRST_REST;
      }
      return worked;
    } catch (RuntimeException failure) {
      rest.until = clock.instant().plus(rest.next);
      LOG.warn("Brainwave is resting from {} for {} after a failure: {}", rest.kind, rest.next,
          failure.toString());
      final Duration longer = rest.next.multipliedBy(3);
      rest.next = longer.compareTo(LONGEST_REST) > 0 ? LONGEST_REST : longer;
      return false;
    }
  }

  /** When one kind of work may be tried again. Only the one scheduled thread touches it. */
  private static final class Rest {

    private final String kind;
    private Instant until = Instant.MIN;
    private Duration next = FIRST_REST;

    private Rest(final String kind) {
      this.kind = kind;
    }
  }

  private boolean writeSchoolSentences() {
    final List<Word> waiting = mongo.find(Query.query(Criteria.where("source").is(Source.SCHOOL)
        .and("sentence").is(null).and("failures").lt(MAX_FAILURES))
        .with(Sort.by("failures", "createdAt")).limit(WordWriter.BATCH), Word.class);
    if (waiting.isEmpty()) {
      return false;
    }
    // Counted first, so a call that hangs or fails is still one try.
    waiting.forEach(this::countFailure);
    final Map<String, Written> written =
        writer.write(waiting.stream().map(Word::text).toList(), null);
    for (final Word word : waiting) {
      final Written result = written.get(word.id());
      final Update update = new Update();
      if (result != null && result.sentence() != null) {
        update.set("sentence", result.sentence()).set("failures", 0)
            .set("problem", null);
      } else if (word.failures() + 1 >= MAX_FAILURES) {
        update.set("problem", NO_SENTENCE);
      } else {
        continue;
      }
      mongo.updateFirst(WordLibrary.byId(word.id()), update, Word.class);
    }
    return true;
  }

  private boolean recordClips() {
    if (!voice.configured()) {
      return false;
    }
    int made = 0;
    for (final Source source : List.of(Source.SCHOOL, Source.STATUTORY, Source.EXTRA)) {
      final List<Word> waiting = mongo.find(Query.query(Criteria.where("source").is(source)
          .and("clip").is(null).and("sentence").ne(null).and("failures").lt(MAX_FAILURES))
          .with(Sort.by("failures", "createdAt", "position")).limit(CLIPS_A_RUN - made),
          Word.class);
      for (final Word word : waiting) {
        if (!record(word)) {
          return made > 0;
        }
        made++;
      }
      if (made >= CLIPS_A_RUN) {
        break;
      }
    }
    return made > 0;
  }

  /** Records one word, or returns false when the month's allowance is used up. */
  private boolean record(final Word word) {
    countFailure(word);
    final Optional<Clip> clip = voice.record(word);
    if (clip.isEmpty()) {
      mongo.updateFirst(WordLibrary.byId(word.id()),
          new Update().set("failures", word.failures()), Word.class);
      return false;
    }
    // Only onto the sentence that was spoken: a grown-up may have changed it meanwhile.
    mongo.updateFirst(Query.query(Criteria.where("_id").is(word.id())
        .and("sentence").is(word.sentence())),
        new Update().set("clip", clip.get()).set("failures", 0), Word.class);
    return true;
  }

  /**
   * Checks one story. One that cannot be checked is left waiting after a few tries, where a
   * grown-up can still let it in.
   */
  private boolean checkStory() {
    final Story story = mongo.findOne(Query.query(Criteria.where("status").is(Status.WAITING)
        .and("failures").lt(MAX_FAILURES)).with(Sort.by("failures", "position", "band")),
        Story.class);
    if (story == null) {
      return false;
    }
    mongo.updateFirst(WordLibrary.byId(story.id()), new Update().inc("failures", 1), Story.class);
    final Verdict verdict = judge.judge(story);
    final Update update = new Update().set("status", verdict.status()).set("note", verdict.note())
        .set("failures", 0);
    for (int place = 0; place < story.questions().size(); place++) {
      if (verdict.wrong().contains(story.questions().get(place).number())) {
        update.set("questions." + place + ".leftOut", true);
      }
    }
    // Only while it is still waiting: what a grown-up decides meanwhile stands.
    mongo.updateFirst(Query.query(Criteria.where("_id").is(story.id())
        .and("status").is(Status.WAITING)), update, Story.class);
    LOG.info("Checked the story {}: {}", story.id(), verdict);
    return true;
  }

  /**
   * Writes a story for a child who will soon have read everything for their years. A few a day at
   * most, whatever becomes of them, so that a run of bad ones cannot cost much.
   */
  private boolean writeStory() {
    final Instant yesterday = clock.instant().minus(Duration.ofDays(1));
    if (mongo.count(Query.query(Criteria.where("from").is(StoryWriter.FROM).and("createdAt")
        .gt(yesterday)), Story.class) >= STORIES_A_DAY) {
      return false;
    }
    // Whoever has fewest left comes first, or one child could have all of a day's stories.
    String band = null;
    int fewest = KEEP_UNREAD;
    for (final Child child : mongo.find(Trials.realChildren(), Child.class)) {
      final int left = unread(child);
      if (left < fewest) {
        fewest = left;
        band = child.band();
      }
    }
    if (band == null) {
      return false;
    }
    final Query ofBand = Query.query(Criteria.where("band").is(band));
    ofBand.fields().include("title", "position");
    final List<Document> held = mongo.find(ofBand, Document.class, Story.COLLECTION);
    mongo.insert(storyWriter.write(band,
        1 + held.stream().mapToInt(story -> story.getInteger("position")).max().orElse(0),
        held.stream().map(story -> story.getString("title")).collect(Collectors.toSet()),
        new Random(), clock.instant()));
    return true;
  }

  /** How many stories for their years a child has not read, with any still to be checked. */
  private int unread(final Child child) {
    final Query readable = Query.query(Criteria.where("band").is(child.band()).orOperator(
        Criteria.where("status").is(Status.APPROVED), Criteria.where("status")
            .is(Status.WAITING).and("failures").lt(MAX_FAILURES)));
    final Set<String> unread =
        new HashSet<>(mongo.findDistinct(readable, "_id", Story.class, String.class));
    mongo.findDistinct(Query.query(Criteria.where("childId").is(child.id())), "storyId",
        ReadingAttempt.class, String.class).forEach(unread::remove);
    return unread.size();
  }

  private void countFailure(final Word word) {
    final Update update = new Update().inc("failures", 1);
    if (word.failures() + 1 >= MAX_FAILURES && word.sentence() != null) {
      update.set("problem", NO_RECORDING);
    }
    mongo.updateFirst(WordLibrary.byId(word.id()), update, Word.class);
  }

  private boolean addExtraWords() {
    if (!voice.configured()) {
      return false; // An extra word is only ever used spoken, so there is nothing to prepare.
    }
    for (final Child child : mongo.find(Trials.realChildren(), Child.class)) {
      final Set<String> seen = words.stickersOf(child.id()).stream().map(Sticker::wordId)
          .collect(Collectors.toSet());
      for (final String band : WordLibrary.bands(child)) {
        final long ready = mongo.find(Query.query(Criteria.where("source").is(Source.EXTRA)
            .and("band").is(band).and("problem").is(null)), Word.class).stream()
            .filter(word -> !seen.contains(word.id())).count();
        if (ready >= KEEP_READY) {
          break; // The years below are only for a child who has used up their own.
        }
        if (addFrom(child, band)) {
          return true;
        }
      }
    }
    return false;
  }

  /** Adds words for one spelling pattern: this week's if there is one, else the least covered. */
  private boolean addFrom(final Child child, final String band) {
    final List<Word> held = mongo.find(Query.query(Criteria.where("_id").exists(true)),
        Word.class);
    final Set<String> heldIds = held.stream().map(Word::id)
        .collect(Collectors.toCollection(HashSet::new));
    final Map<String, Long> covered = held.stream()
        .collect(Collectors.groupingBy(Word::pattern, Collectors.counting()));
    final Set<String> thisWeek = words.currentSet(child.id())
        .map(set -> words.byIds(set.words()).values().stream().map(Word::pattern)
            .collect(Collectors.toSet())).orElse(Set.of());
    final List<SpellingPattern> patterns = new ArrayList<>(book.patterns(band));
    patterns.sort(Comparator.<SpellingPattern>comparingInt(pattern ->
        thisWeek.contains(pattern.key()) && covered.getOrDefault(pattern.key(), 0L) < KEEP_READY
            ? 0 : 1).thenComparing(pattern -> covered.getOrDefault(pattern.key(), 0L)));
    for (final SpellingPattern pattern : patterns) {
      final List<WordBook.Candidate> candidates = book.candidates(pattern, heldIds, NEW_WORDS);
      if (!candidates.isEmpty()) {
        add(pattern, band, candidates);
        return true;
      }
    }
    return false;
  }

  private void add(final SpellingPattern pattern, final String band,
      final List<WordBook.Candidate> candidates) {
    final Map<String, Written> written = writer.write(
        candidates.stream().map(WordBook.Candidate::word).toList(), pattern.label());
    if (written.isEmpty()) {
      throw new IllegalStateException("The model returned no sentences");
    }
    int kept = 0;
    for (final WordBook.Candidate candidate : candidates) {
      final Written result = written.get(candidate.word());
      // Nobody listens to extra words, so one that could be said wrongly is simply not used.
      final boolean use = result != null && result.sentence() != null && result.suitable()
          && result.fits() && !result.ambiguous();
      mongo.save(new Word(candidate.word(), candidate.word(),
          use ? Source.EXTRA : Source.LEFT_OUT, band, pattern.key(), 0, candidate.level(),
          candidate.tricky(), use ? result.sentence() : null, null, null, 0, clock.instant()));
      kept += use ? 1 : 0;
    }
    LOG.info("Brainwave added {} of {} words for {}", kept, candidates.size(), pattern.key());
  }
}
