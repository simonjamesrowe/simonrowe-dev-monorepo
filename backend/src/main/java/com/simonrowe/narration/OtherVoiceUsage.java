package com.simonrowe.narration;

import java.time.Instant;

/** Something else that spends the same monthly voice allowance as the site's narration. */
public interface OtherVoiceUsage {

  /** Characters it has sent to the voice in the calendar month (UTC) holding {@code now}. */
  long charactersThisMonth(Instant now);
}
