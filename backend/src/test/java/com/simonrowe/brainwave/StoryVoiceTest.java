package com.simonrowe.brainwave;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.simonrowe.brainwave.Story.Recording;
import com.simonrowe.narration.NarrationProperties;
import com.simonrowe.narration.NarrationSynthesizer;
import com.simonrowe.narration.NarrationSynthesizer.Synthesis;
import com.simonrowe.narration.NarrationTimings;
import java.time.Clock;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Where each sentence of a story starts in its recording. */
class StoryVoiceTest {

  private static final Story STORY = StoryBook.read(java.time.Instant.EPOCH).getFirst();

  private final NarrationSynthesizer google = mock(NarrationSynthesizer.class);
  private final ClipStore clips = mock(ClipStore.class);
  private final VoiceAllowance allowance = mock(VoiceAllowance.class);
  private StoryVoice voice;

  @BeforeEach
  void setUp() {
    final NarrationProperties narration = mock(NarrationProperties.class);
    when(narration.voiceName()).thenReturn("en-AU-Chirp3-HD-Achird");
    voice = new StoryVoice(google, narration, clips, allowance, Clock.systemUTC());
  }

  @Test
  void sentencesStartWhereTheirFirstWordDoesHoweverTheVoiceSplitThem() {
    // Google is sent short sentences joined together, so its pieces are not the story's.
    final NarrationTimings timings = NarrationTimings.of(
        List.of("“Help! Oh, help!” Nobody came.", "Then it rained."), List.of(4.0, 2.0));
    final List<Integer> starts =
        StoryVoice.starts(List.of("“Help!", "Oh, help!”", "Nobody came.", "Then it rained."),
            timings);

    assertThat(starts).hasSize(4).isSorted();
    assertThat(starts.getFirst()).isEqualTo(400);
    assertThat(starts.getLast()).isEqualTo(4400);
    assertThatThrownBy(() -> StoryVoice.starts(List.of("“Help!"), timings))
        .hasMessageContaining("number of words");
  }

  @Test
  void recordsTheWholeStoryAsAnExtra() {
    final byte[] audio = WordVoiceTest.recording("eighth.mp3");
    when(allowance.take(anyInt(), eq(true), any())).thenReturn(true);
    when(google.synthesize(anyString(), any())).thenAnswer(call -> new Synthesis(audio,
        NarrationTimings.of(List.of((String) call.getArgument(0)), List.of(90.0))));

    final Recording recording = voice.record(STORY).orElseThrow();

    assertThat(recording.startsMs()).hasSameSizeAs(STORY.sentences()).isSorted();
    assertThat(recording.durationMs()).isPositive();
    verify(clips).store(recording.file(), audio);
  }

  @Test
  void asksGoogleForNothingOnceTheAllowanceHasRunOut() {
    assertThat(voice.record(STORY)).isEmpty();
    verifyNoInteractions(google, clips);
  }
}
