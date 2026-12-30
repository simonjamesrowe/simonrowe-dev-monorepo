package com.simonrowe.brainwave;

import com.simonrowe.brainwave.SpeechParts.Part;
import com.simonrowe.brainwave.Word.Clip;
import com.simonrowe.narration.NarrationProperties;
import com.simonrowe.narration.NarrationProvider;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Records words in the same voice as the rest of the site. */
@Component
public class WordVoice {

  /** Played from slightly before the word, so its first sound is not clipped. */
  private static final int LEAD_IN_MS = 90;
  /**
   * The pause before the last word, and the longest that word takes. Measured on 97 recordings:
   * pauses of 408 to 816 ms against 312 at most for a comma, and words of up to 900.
   */
  private static final int PAUSE_MS = 350;
  private static final int LONGEST_WORD_MS = 1_500;

  private final NarrationProvider voice;
  private final NarrationProperties narration;
  private final ClipStore clips;
  private final VoiceAllowance allowance;
  private final Clock clock;

  public WordVoice(final NarrationProvider voice, final NarrationProperties narration,
      final ClipStore clips, final VoiceAllowance allowance, final Clock clock) {
    this.voice = voice;
    this.narration = narration;
    this.clips = clips;
    this.allowance = allowance;
    this.clock = clock;
  }

  /** Whether the voice can be used on this server. */
  public boolean configured() {
    return voice.isConfigured();
  }

  /** Records a word, or returns empty when this month's allowance has run out. */
  Optional<Clip> record(final Word word) {
    final String markup = markup(word);
    final String name = ClipStore.nameFor(narration.voiceName(), markup);
    final Instant now = clock.instant();
    byte[] audio = clips.read(name).orElse(null);
    if (audio == null) {
      if (!allowance.take(markup.length(), word.source() == Word.Source.EXTRA, now)) {
        return Optional.empty();
      }
      audio = voice.synthesizeMarkup(markup);
      if (SpeechParts.of(audio).isEmpty()) {
        throw new IllegalStateException("The recording of " + word.id() + " could not be read");
      }
      clips.store(name, audio);
    }
    return Optional.of(new Clip(name, wordStart(SpeechParts.of(audio)),
        SpeechParts.durationMs(audio), now));
  }

  /**
   * Where the word on its own starts, or 0, which plays the whole recording again, when that
   * cannot be told. A comma in the sentence splits it, so there may be more than three parts.
   */
  static int wordStart(final List<Part> parts) {
    if (parts.size() < 3) {
      return 0;
    }
    final Part last = parts.getLast();
    final boolean alone = last.startMs() - parts.get(parts.size() - 2).endMs() >= PAUSE_MS
        && last.endMs() - last.startMs() <= LONGEST_WORD_MS;
    return alone ? Math.max(0, last.startMs() - LEAD_IN_MS) : 0;
  }

  static String markup(final Word word) {
    return "%s. [pause] %s [pause] %s.".formatted(word.text(), word.sentence(), word.text());
  }
}
