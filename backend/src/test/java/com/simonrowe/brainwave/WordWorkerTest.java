package com.simonrowe.brainwave;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.simonrowe.AbstractIntegrationTest;
import com.simonrowe.brainwave.Story.Status;
import com.simonrowe.brainwave.StoryJudge.Verdict;
import com.simonrowe.brainwave.Word.Clip;
import com.simonrowe.brainwave.Word.Source;
import com.simonrowe.brainwave.WordWriter.Written;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

/** The work done in the background: sentences, recordings, extra words, allowance, reminder. */
class WordWorkerTest extends AbstractIntegrationTest {

  // A Monday at six in the evening in London.
  private static final Instant NOW = Instant.parse("2027-01-11T18:00:00Z");

  @Autowired
  private BrainwaveMongo brainwave;

  @Autowired
  private WordBook book;

  private final MutableClock clock = new MutableClock();
  private final WordWriter writer = mock(WordWriter.class);
  private final WordVoice voice = mock(WordVoice.class);
  private final StoryJudge judge = mock(StoryJudge.class);
  private MongoTemplate mongo;
  private WordLibrary words;
  private WordWorker worker;

  @BeforeEach
  void setUp() {
    mongo = brainwave.template();
    BrainwaveTestData.empty(mongo);
    words = new WordLibrary(brainwave, book, clock);
    worker = new WordWorker(brainwave, words, book, writer, voice, judge,
        properties(100, 60), clock);
    when(voice.configured()).thenReturn(true);
    when(voice.record(any())).thenReturn(Optional.of(new Clip("c.mp3", 1, 2, NOW)));
    mongo.insert(new Child("ziggy", "family", "Ziggy", "owl", 6, "x", DayOfWeek.MONDAY, NOW));
    mongo.insert(new Family("family", "owner", "parent@example.com", NOW));
  }

  private static BrainwaveProperties properties(final long all, final long extras) {
    return new BrainwaveProperties(true, "x", "x", "m", true, all, extras,
        "https://brainwave.example", "from@example.com", true);
  }

  private Word word(final String id) {
    return mongo.findById(id, Word.class);
  }

  @Test
  void schoolWordGetsSentenceThenRecordingAndLooksForAnother() {
    words.addSet(mongo.findById("ziggy", Child.class), List.of("Knight", "Wind"));
    when(writer.write(anyList(), isNull())).thenReturn(Map.of(
        "knight", new Written("The knight rode home.", true, true, false),
        "wind", new Written("The wind blew hard.", true, true, true)));

    assertThat(worker.run()).isTrue();
    assertThat(word("knight").sentence()).isEqualTo("The knight rode home.");
    assertThat(word("knight").problem()).isNull();
    assertThat(word("wind").problem()).as("the sentence says which is meant").isNull();

    assertThat(worker.run()).isTrue();
    assertThat(word("knight").clip()).isNotNull();
    assertThat(word("wind").playable()).as("without anybody listening to it").isTrue();
    assertThat(word("knight").failures()).isZero();
  }

  @Test
  void wordNobodyCanWriteForIsHandedToSomebodyInsteadOfTriedForEver() {
    words.addSet(mongo.findById("ziggy", Child.class), List.of("Knight"));
    when(writer.write(anyList(), any())).thenReturn(Map.of());
    when(voice.configured()).thenReturn(false);

    for (int run = 0; run < WordWorker.MAX_FAILURES; run++) {
      assertThat(worker.run()).isTrue();
    }
    assertThat(worker.run()).isFalse();
    assertThat(word("knight").problem()).isEqualTo(WordWorker.NO_SENTENCE);
  }

  @Test
  void failedRecordingMovesOnToTheNextWordAndIsFlaggedInTheEnd() {
    insert("bad", Source.SCHOOL);
    when(voice.record(any())).thenThrow(new IllegalStateException("down"));
    for (int run = 0; run < WordWorker.MAX_FAILURES; run++) {
      assertThat(worker.run()).isFalse();
      assertThat(worker.run()).as("rests before trying again").isFalse();
      assertThat(word("bad").failures()).isEqualTo(run + 1);
      clock.now = clock.now.plus(Duration.ofHours(3));
    }
    assertThat(word("bad").problem()).isEqualTo(WordWorker.NO_RECORDING);
  }

  @Test
  void wordsWithSentencesAreStillRecordedWhileTheModelIsDown() {
    words.addSet(mongo.findById("ziggy", Child.class), List.of("Knight"));
    insert("ready", Source.SCHOOL);
    when(writer.write(anyList(), any())).thenThrow(new IllegalStateException("no model"));

    assertThat(worker.run()).isTrue();
    assertThat(word("ready").clip()).isNotNull();
    assertThat(word("knight").failures()).isEqualTo(1);

    clock.now = clock.now.plus(Duration.ofMinutes(5));
    worker.run();
    assertThat(word("knight").failures()).as("tried again after five minutes").isEqualTo(2);
    clock.now = clock.now.plus(Duration.ofMinutes(5));
    worker.run();
    assertThat(word("knight").failures()).as("then left for longer").isEqualTo(2);
  }

  @Test
  void usedUpAllowanceIsNotCountedAsTheWordsFault() {
    insert("knight", Source.SCHOOL);
    for (int id = 0; id < WordWorker.KEEP_READY; id++) {
      insert("extra" + id, Source.EXTRA);
    }
    when(voice.record(any())).thenReturn(Optional.empty());

    assertThat(worker.run()).isFalse();
    assertThat(word("knight").failures()).isZero();
  }

  private Story seedStory() {
    // Without a voice there is nothing else for the worker to do.
    when(voice.configured()).thenReturn(false);
    return mongo.insert(StoryBook.read(NOW).getFirst());
  }

  private Story story(final String id) {
    return mongo.findById(id, Story.class);
  }

  @Test
  void storyThatPassesTheCheckGoesInWithoutItsBadQuestions() {
    final String id = seedStory().id();
    when(judge.judge(any())).thenReturn(new Verdict(Status.APPROVED, Set.of(3), "Not 3."));

    assertThat(worker.run()).isTrue();

    assertThat(story(id).status()).isEqualTo(Status.APPROVED);
    assertThat(story(id).note()).isEqualTo("Not 3.");
    assertThat(story(id).failures()).isZero();
    assertThat(story(id).questions()).filteredOn(StoryQuestion::leftOut)
        .extracting(StoryQuestion::number).containsExactly(3);
    assertThat(worker.run()).as("once is enough").isFalse();
  }

  @Test
  void whatGrownUpDecidesDuringTheCheckStands() {
    final String id = seedStory().id();
    when(judge.judge(any())).thenAnswer(call -> {
      new StoryShelf(brainwave).decide(id, Status.LEFT_OUT);
      return new Verdict(Status.APPROVED, Set.of(1), null);
    });

    worker.run();

    assertThat(story(id).status()).isEqualTo(Status.LEFT_OUT);
    assertThat(story(id).asked()).hasSameSizeAs(story(id).questions());
  }

  @Test
  void storyThatCannotBeCheckedWaitsAndIsNotTriedForEver() {
    final String id = seedStory().id();
    when(judge.judge(any())).thenThrow(new IllegalStateException("no model"));

    for (int run = 0; run < WordWorker.MAX_FAILURES + 1; run++) {
      assertThat(worker.run()).isFalse();
      assertThat(worker.run()).as("rests before trying again").isFalse();
      clock.now = clock.now.plus(Duration.ofHours(3));
    }

    verify(judge, times(WordWorker.MAX_FAILURES)).judge(any());
    assertThat(story(id).status()).isEqualTo(Status.WAITING);
  }

  @Test
  void addsOnlySuitableExtraWordsAndNeverAsksAboutTheRestAgain() {
    final ArgumentCaptor<List<String>> asked = ArgumentCaptor.captor();
    when(writer.write(asked.capture(), anyString())).thenAnswer(call -> {
      final List<String> list = call.getArgument(0);
      final Map<String, Written> written = new HashMap<>();
      for (int i = 0; i < list.size(); i++) {
        written.put(list.get(i), new Written("A sentence.", i != 0, i != 1, i == 2));
      }
      return written;
    });

    assertThat(worker.run()).isTrue();
    final List<String> first = asked.getValue();
    assertThat(first.subList(0, 3)).allSatisfy(left ->
        assertThat(word(left).source()).isEqualTo(Source.LEFT_OUT));
    assertThat(word(first.get(3)).source()).isEqualTo(Source.EXTRA);
    assertThat(word(first.get(3)).playable()).as("not before it is recorded").isFalse();

    int runs = 0;
    while (worker.run() && runs < 60) {
      runs++;
    }
    assertThat(runs).as("stops once enough are ready").isLessThan(60);
    assertThat(asked.getAllValues().stream().flatMap(List::stream).toList())
        .doesNotHaveDuplicates();
    assertThat(mongo.count(Query.query(Criteria.where("source").is(Source.EXTRA)
        .and("clip").ne(null)), Word.class))
        .isBetween((long) WordWorker.KEEP_READY, WordWorker.KEEP_READY + 25L);
  }

  @Test
  void allowanceIsNeverOverspentAndExtrasStopFirst() {
    final VoiceAllowance allowance = new VoiceAllowance(brainwave, properties(100, 60));

    assertThat(allowance.take(50, true, NOW)).isTrue();
    assertThat(allowance.take(20, true, NOW)).as("over the extras' share").isFalse();
    assertThat(allowance.take(50, false, NOW)).isTrue();
    assertThat(allowance.take(1, false, NOW)).as("over the month").isFalse();
    assertThat(allowance.charactersThisMonth(NOW)).isEqualTo(100);
    assertThat(allowance.take(1, true, Instant.parse("2027-02-01T00:00:00Z"))).isTrue();
  }

  @Test
  void remindsTheGrownUpOnceWordsAreDueAndNotAdded() {
    final JavaMailSender mail = mock(JavaMailSender.class);
    final ScanReminder reminder =
        new ScanReminder(brainwave, mail, properties(1, 1), clock);
    final ArgumentCaptor<SimpleMailMessage> sent = ArgumentCaptor.captor();

    reminder.remind();
    verify(mail, times(1)).send(sent.capture());
    assertThat(sent.getValue().getTo()).containsExactly("parent@example.com");
    assertThat(sent.getValue().getText()).contains("Ziggy", "https://brainwave.example/");

    words.addSet(mongo.findById("ziggy", Child.class), List.of("Knight"));
    final JavaMailSender quiet = mock(JavaMailSender.class);
    new ScanReminder(brainwave, quiet, properties(1, 1), clock).remind();
    verify(quiet, never()).send(any(SimpleMailMessage.class));
  }

  private void insert(final String id, final Source source) {
    mongo.insert(new Word(id, id, source, "5-6", "p", 0, 10, id, "A sentence.", null, null, 0,
        NOW));
  }

  private static final class MutableClock extends Clock {

    private Instant now = NOW;

    @Override
    public ZoneOffset getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(final ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return now;
    }
  }
}
