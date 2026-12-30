package com.simonrowe.brainwave;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.simonrowe.brainwave.WordSheetReader.ReadWord;
import com.simonrowe.brainwave.WordWriter.Written;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

/** What a model says is checked before any of it is used. */
class WordReadersTest {

  private static final byte[] JPEG = {(byte) 0xff, (byte) 0xd8, (byte) 0xff, 0, 0};

  private final BrainwaveModel model = mock(BrainwaveModel.class);
  private final WordBook book = new WordBook();
  private final WordWriter writer = new WordWriter(model, book);
  private final WordSheetReader reader = new WordSheetReader(model, book);

  private void answers(final String json) {
    when(model.ask(any(), any(), any(), any(), any())).thenReturn(json);
  }

  @Test
  void keepsOnlySentencesThatHoldTheWordOnceAndNothingUnsuitable() {
    answers("""
        {"words":[
         {"word":"sign","sentence":"The sign points to the sea.","suitable":true,"fits":true,
          "ambiguous":false},
         {"word":"gnome","sentence":"A gnome met a gnome.","suitable":true,"fits":true,
          "ambiguous":false},
         {"word":"knife","sentence":"He used the knife to kill.","suitable":true,"fits":true,
          "ambiguous":false},
         {"word":"extra","sentence":"Nobody asked for extra.","suitable":true,"fits":true,
          "ambiguous":false}]}""");

    final Map<String, Written> written =
        writer.write(List.of("sign", "gnome", "knife", "missing"), "Silent letters");

    assertThat(written).containsOnlyKeys("sign", "gnome", "knife");
    assertThat(written.get("sign").sentence()).isEqualTo("The sign points to the sea.");
    assertThat(written.get("gnome").sentence()).as("the word twice").isNull();
    assertThat(written.get("knife").sentence()).as("a blocked word").isNull();
  }

  @Test
  void sentenceMustBePlainWords() {
    assertThat(writer.usable("sign", "The sign points to the sea.")).isTrue();
    assertThat(writer.usable("sign", "The signs point to the sea.")).isFalse();
    assertThat(writer.usable("sign", "the sign points to the sea.")).isFalse();
    assertThat(writer.usable("sign", "The sign [pause] points to sea.")).isFalse();
    assertThat(writer.usable("sign", "The sign says <break/> hello.")).isFalse();
  }

  @Test
  void brokenAnswerIsNoWordsRatherThanAnError() {
    answers("sorry");
    assertThat(writer.write(List.of("sign"), null)).isEmpty();
  }

  @Test
  void marksWordsToCheckInsteadOfCorrectingThem() {
    answers("""
        {"words":[{"letters":"K n i g h t","text":"Knight","unsure":false},
         {"letters":"k n i g h t","text":"knight","unsure":false},
         {"letters":"w e n s d a y","text":"wensday","unsure":false},
         {"letters":"g n o m e","text":"gnome","unsure":true},
         {"letters":"w e l l - k n o w n","text":"well-known","unsure":false},
         {"letters":"r e c i e v e","text":"receive","unsure":false},
         {"letters":"W e e k 3","text":"Week 3!","unsure":false}]}""");

    assertThat(reader.read(JPEG)).startsWith(new ReadWord("Knight", false),
        new ReadWord("wensday", true), new ReadWord("gnome", true))
        .endsWith(new ReadWord("receive", true)).hasSize(5);
  }

  @Test
  void pageThatIsMostlyGuessworkIsNotRead() {
    answers("""
        {"words":[{"letters":"s i g n","text":"sign","unsure":true},
         {"letters":"g n o m e","text":"gnome","unsure":true},
         {"letters":"k n i g h t","text":"knight","unsure":false}]}""");

    assertThat(reader.read(JPEG)).isEmpty();
  }

  @Test
  void onlyPhotosAreSentToTheModel() {
    assertThatThrownBy(() -> reader.read("%PDF-1.7 something".getBytes()))
        .isInstanceOf(ResponseStatusException.class).hasMessageContaining("JPEG");
  }
}
