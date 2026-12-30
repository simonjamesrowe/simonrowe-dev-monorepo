package com.simonrowe.brainwave;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.simonrowe.brainwave.SpeechParts.Part;
import com.simonrowe.brainwave.Word.Clip;
import com.simonrowe.brainwave.Word.Source;
import com.simonrowe.narration.NarrationProperties;
import com.simonrowe.narration.NarrationProvider;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Uses three real recordings of "word. sentence. word." from the site's own Google voice. */
class WordVoiceTest {

  private static final Instant NOW = Instant.parse("2027-01-11T16:00:00Z");

  @TempDir
  private Path media;

  private final NarrationProvider google = mock(NarrationProvider.class);
  private final VoiceAllowance allowance = mock(VoiceAllowance.class);
  private WordVoice voice;

  @BeforeEach
  void setUp() {
    final NarrationProperties narration = mock(NarrationProperties.class);
    when(narration.voiceName()).thenReturn("en-AU-Chirp3-HD-Achird");
    when(allowance.take(anyInt(), anyBoolean(), any())).thenReturn(true);
    voice = new WordVoice(google, narration, clips(), allowance,
        Clock.fixed(NOW, ZoneOffset.UTC));
  }

  private ClipStore clips() {
    return new ClipStore(new BrainwaveProperties(true, "x", media.toString(), "m", "s", false, 1, 1,
        "", "", false));
  }

  static byte[] recording(final String name) {
    try (InputStream in = WordVoiceTest.class.getResourceAsStream("/brainwave/" + name)) {
      return in.readAllBytes();
    } catch (IOException exception) {
      throw new IllegalStateException(exception);
    }
  }

  static Word word(final String text, final Source source, final String sentence) {
    return new Word(text, text, source, "5-6", "list-5-6", 1, 10, text, sentence, null, null, 0,
        NOW);
  }

  @ParameterizedTest
  @CsvSource({"eighth.mp3", "separate.mp3", "yacht.mp3"})
  void findsTheThreeSpokenParts(final String file) {
    final byte[] audio = recording(file);
    final List<Part> parts = SpeechParts.of(audio);

    assertThat(parts).hasSize(3);
    assertThat(parts.get(1).endMs() - parts.get(1).startMs())
        .as("the sentence is the longest part")
        .isGreaterThan(parts.get(0).endMs() - parts.get(0).startMs());
    // 32 kbit/s is four bytes a millisecond.
    assertThat(SpeechParts.durationMs(audio)).isCloseTo(audio.length / 4, within(30));
    assertThat(parts.getLast().endMs()).isLessThanOrEqualTo(SpeechParts.durationMs(audio));
  }

  @Test
  void unreadableAudioIsNotKept() {
    assertThat(SpeechParts.of("not an mp3 at all".getBytes())).isEmpty();
    final byte[] cut = java.util.Arrays.copyOf(recording("yacht.mp3"), 9_999);
    assertThat(SpeechParts.of(cut)).isEmpty();

    when(google.synthesizeMarkup(anyString())).thenReturn(cut);
    final Word yacht = word("yacht", Source.SCHOOL, "The yacht sailed.");
    assertThatThrownBy(() -> voice.record(yacht)).isInstanceOf(IllegalStateException.class);
    assertThat(clips().read(ClipStore.nameFor("en-AU-Chirp3-HD-Achird", WordVoice.markup(yacht))))
        .as("so the next try is a new recording").isEmpty();
  }

  @Test
  void wordOnItsOwnIsFoundWhenCommaSplitsTheSentence() {
    final Part word = new Part(0, 700);
    assertThat(WordVoice.wordStart(List.of(word, new Part(1200, 3000), new Part(3600, 4300))))
        .isEqualTo(3510);
    assertThat(WordVoice.wordStart(List.of(word, new Part(1200, 2000), new Part(2300, 3400),
        new Part(3900, 4600)))).as("a comma in the sentence").isEqualTo(3810);
    assertThat(WordVoice.wordStart(List.of(word, new Part(1200, 2000), new Part(2300, 3400))))
        .as("a comma's pause, so the word is not on its own").isZero();
    assertThat(WordVoice.wordStart(List.of(word, new Part(1200, 2000), new Part(2600, 4400))))
        .as("too long to be one word").isZero();
    assertThat(WordVoice.wordStart(List.of(word, new Part(1200, 3000)))).isZero();
    assertThat(WordVoice.wordStart(List.of())).isZero();
  }

  @Test
  void recordsTheWordTheSentenceAndTheWordAndPaysOnce() {
    when(google.synthesizeMarkup("yacht. [pause] The yacht sailed. [pause] yacht."))
        .thenReturn(recording("yacht.mp3"));
    final Word yacht = word("yacht", Source.EXTRA, "The yacht sailed.");

    final Clip first = voice.record(yacht).orElseThrow();
    final Clip second = voice.record(yacht).orElseThrow();

    assertThat(first.file()).matches("[0-9a-f]{64}\\.mp3")
        .isEqualTo(second.file());
    assertThat(clips().read(first.file())).hasValue(recording("yacht.mp3"));
    final Part last = SpeechParts.of(recording("yacht.mp3")).getLast();
    assertThat(first.wordStartMs()).isBetween(last.startMs() - 100, last.startMs());
    verify(google, times(1)).synthesizeMarkup(anyString());
    verify(allowance, times(1)).take(47, true, NOW);
  }

  @Test
  void saysNothingOnceTheMonthIsUsedUp() {
    when(allowance.take(anyInt(), anyBoolean(), any())).thenReturn(false);

    assertThat(voice.record(word("yacht", Source.EXTRA, "The yacht sailed.")))
        .isEqualTo(Optional.empty());
    verify(google, never()).synthesizeMarkup(anyString());
  }

  @Test
  void onlyRecordingsCanBeRead() {
    assertThat(clips().read("../../etc/passwd")).isEmpty();
    assertThat(clips().read("a".repeat(64) + ".mp3")).isEmpty();
  }
}
