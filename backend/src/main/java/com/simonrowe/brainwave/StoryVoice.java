package com.simonrowe.brainwave;

import com.simonrowe.brainwave.Story.Recording;
import com.simonrowe.narration.NarrationProperties;
import com.simonrowe.narration.NarrationSynthesizer;
import com.simonrowe.narration.NarrationSynthesizer.Synthesis;
import com.simonrowe.narration.NarrationTimings;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Reads stories aloud in the site's voice, a sentence at a time, so that the page can mark the
 * sentence being read.
 */
@Component
public class StoryVoice {

  private final NarrationSynthesizer voice;
  private final NarrationProperties narration;
  private final ClipStore clips;
  private final VoiceAllowance allowance;
  private final Clock clock;

  public StoryVoice(final NarrationSynthesizer voice, final NarrationProperties narration,
      final ClipStore clips, final VoiceAllowance allowance, final Clock clock) {
    this.voice = voice;
    this.narration = narration;
    this.clips = clips;
    this.allowance = allowance;
    this.clock = clock;
  }

  /** Records a story, or returns empty when this month's allowance has run out. */
  Optional<Recording> record(final Story story) {
    final List<String> sentences = story.sentences();
    final String script = String.join(" ", sentences);
    if (!allowance.take(script.length(), true, clock.instant())) {
      return Optional.empty();
    }
    final Synthesis read = voice.synthesize(script, () -> { });
    final List<Integer> starts = starts(sentences, read.timings());
    final String file = ClipStore.nameFor(narration.voiceName(), script);
    clips.store(file, read.audio());
    return Optional.of(new Recording(file, starts, SpeechParts.durationMs(read.audio())));
  }

  /** When each sentence starts, which is when its first word is said. */
  static List<Integer> starts(final List<String> sentences, final NarrationTimings timings) {
    final List<Integer> starts = new ArrayList<>();
    int word = 0;
    for (final String sentence : sentences) {
      starts.add((int) Math.round(timings.words().get(word).s() * 1000));
      word += sentence.split("\\s++").length;
    }
    if (word != timings.words().size()) {
      throw new IllegalStateException("The recording has a different number of words");
    }
    return starts;
  }
}
