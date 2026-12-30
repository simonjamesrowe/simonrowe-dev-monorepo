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
  static final String ODD_PARTS = "The recording did not come out as word, sentence, word.";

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

  /** A recording, and what was odd about it, if anything. */
  record Recording(Clip clip, String problem) {
  }

  /** Whether the voice can be used on this server. */
  public boolean configured() {
    return voice.isConfigured();
  }

  /** Records a word, or returns empty when this month's allowance has run out. */
  Optional<Recording> record(final Word word) {
    final String markup = markup(word);
    final String name = ClipStore.nameFor(narration.voiceName(), markup);
    final Instant now = clock.instant();
    byte[] audio = clips.read(name).orElse(null);
    if (audio == null) {
      if (!allowance.take(markup.length(), word.source() == Word.Source.EXTRA, now)) {
        return Optional.empty();
      }
      audio = voice.synthesizeMarkup(markup);
      clips.store(name, audio);
    }
    final List<Part> parts = SpeechParts.of(audio);
    final int start = parts.isEmpty() ? 0 : Math.max(0, parts.getLast().startMs() - LEAD_IN_MS);
    return Optional.of(new Recording(
        new Clip(name, start, SpeechParts.durationMs(audio), now),
        parts.size() == 3 ? null : ODD_PARTS));
  }

  static String markup(final Word word) {
    return "%s. [pause] %s [pause] %s.".formatted(word.text(), word.sentence(), word.text());
  }
}
