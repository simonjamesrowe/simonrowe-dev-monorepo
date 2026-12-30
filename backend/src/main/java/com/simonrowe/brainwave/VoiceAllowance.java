package com.simonrowe.brainwave;

import com.simonrowe.narration.OtherVoiceUsage;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

/**
 * How much Brainwave may ask the voice to say in a month. The site's narration shares the same
 * free allowance and counts what is spent here, and extra words have a smaller cap of their own
 * so an endless supply of them can never leave a school word without a recording.
 */
@Component
public class VoiceAllowance implements OtherVoiceUsage {

  private static final DateTimeFormatter MONTH =
      DateTimeFormatter.ofPattern("yyyy-MM").withZone(ZoneOffset.UTC);

  private final MongoTemplate mongo;
  private final BrainwaveProperties properties;

  public VoiceAllowance(final BrainwaveMongo mongo, final BrainwaveProperties properties) {
    this.mongo = mongo.template();
    this.properties = properties;
  }

  /**
   * Takes the characters if they fit, before they are sent, so a failed call still counts: the
   * check and the taking are one database update, and two at once cannot both take the last.
   */
  boolean take(final int characters, final boolean extra, final Instant now) {
    final Query month = Query.query(Criteria.where("_id").is(MONTH.format(now)));
    mongo.upsert(month, new Update().setOnInsert("characters", 0L)
        .setOnInsert("extraCharacters", 0L), VoiceMonth.class);
    final Criteria room = Criteria.where("_id").is(MONTH.format(now))
        .and("characters").lte(properties.monthlyVoiceCharacters() - characters);
    final Update spend = new Update().inc("characters", (long) characters);
    if (extra) {
      room.and("extraCharacters").lte(properties.monthlyExtraVoiceCharacters() - characters);
      spend.inc("extraCharacters", (long) characters);
    }
    return mongo.updateFirst(Query.query(room), spend, VoiceMonth.class).getModifiedCount() == 1;
  }

  @Override
  public long charactersThisMonth(final Instant now) {
    final VoiceMonth month = mongo.findById(MONTH.format(now), VoiceMonth.class);
    return month == null ? 0 : month.characters();
  }
}
