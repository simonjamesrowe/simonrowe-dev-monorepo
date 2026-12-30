package com.simonrowe.migration.changeunits;

import static org.assertj.core.api.Assertions.assertThat;

import com.simonrowe.AbstractIntegrationTest;
import com.simonrowe.brainwave.BrainwaveMongo;
import com.simonrowe.brainwave.BrainwaveTestData;
import com.simonrowe.brainwave.Word;
import com.simonrowe.brainwave.Word.Clip;
import com.simonrowe.brainwave.Word.Source;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;

class V079SettleBrainwaveWordsTest extends AbstractIntegrationTest {

  private static final Instant NOW = Instant.parse("2027-01-04T10:00:00Z");

  @Autowired
  private BrainwaveMongo brainwave;

  @Test
  void letsGoOfWhatTheWorkerFlaggedAndNothingElse() {
    final MongoTemplate mongo = brainwave.template();
    BrainwaveTestData.empty(mongo);
    insert(mongo, "minute", "Can be said two ways. Listen to it.");
    insert(mongo, "according", "The recording did not come out as word, sentence, word.");
    insert(mongo, "yacht", "A child said this sounded wrong.");
    insert(mongo, "knight", null);

    new V079SettleBrainwaveWords().execution(brainwave);

    for (final String settled : List.of("minute", "according")) {
      final Word word = mongo.findById(settled, Word.class);
      assertThat(word.problem()).isNull();
      assertThat(word.clip()).as("so the worker reads the recording again").isNull();
      assertThat(word.failures()).isZero();
    }
    assertThat(mongo.findById("yacht", Word.class).problem()).isNotNull();
    assertThat(mongo.findById("yacht", Word.class).clip()).isNotNull();
    assertThat(mongo.findById("knight", Word.class).clip()).isNotNull();
  }

  private static void insert(final MongoTemplate mongo, final String id, final String problem) {
    mongo.insert(new Word(id, id, Source.SCHOOL, "5-6", "p", 0, 10, id, "A sentence.",
        new Clip("c.mp3", 0, 900, NOW), problem, 2, NOW));
  }
}
