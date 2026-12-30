package com.simonrowe.brainwave;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.simonrowe.brainwave.WordSheetReader.ReadWord;
import com.simonrowe.brainwave.WordWriter.Written;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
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

  /** The two readings of a photo happen at once, so which of them gets which answer varies. */
  private void readings(final String one, final String other) {
    when(model.ask(any(), any(), any(), any(), any())).thenReturn(one, other);
  }

  private static String page(final String... words) {
    return "{\"words\":[" + Stream.of(words).map(word -> {
      final String text = word.replace("?", "");
      return """
          {"letters":"%s","text":"%s","unsure":%s}""".formatted(
              String.join(" ", text.split("")), text, word.endsWith("?"));
    }).collect(Collectors.joining(",")) + "]}";
  }

  @Test
  void wordsBothReadingsAgreeOnNeedNobody() {
    readings(page("Knight", "gnome", "knight", "well-known", "Week 3!"),
        page("knight", "gnome?", "well-known"));

    assertThat(reader.read(JPEG)).noneMatch(ReadWord::check)
        .extracting(word -> word.text().toLowerCase(Locale.ROOT))
        .containsExactly("knight", "gnome", "well-known");
  }

  @Test
  void asksAboutWordOnlyOneReadingFoundOrThatIsNotOne() {
    readings(page("sign", "knight", "wensday"), page("sign", "night", "wensday"));

    assertThat(reader.read(JPEG)).containsExactlyInAnyOrder(new ReadWord("sign", false),
        new ReadWord("knight", true), new ReadWord("night", true),
        new ReadWord("wensday", true));
  }

  @Test
  void asksAboutWordBothReadingsGuessedAt() {
    readings(page("sign", "knight", "gnome?"), page("sign", "knight", "gnome?"));

    assertThat(reader.read(JPEG)).filteredOn(ReadWord::check).extracting(ReadWord::text)
        .containsExactly("gnome");
  }

  @Test
  void copyingMistakePutRightNeedsNobodyUnlessItSpellsAnotherWord() {
    answers("""
        {"words":[{"letters":"r e c i e v e","text":"receive","unsure":false},
         {"letters":"d e s e r t","text":"dessert","unsure":false}]}""");

    assertThat(reader.read(JPEG)).containsExactly(new ReadWord("receive", false),
        new ReadWord("dessert", true));
  }

  @Test
  void everyWordIsAskedAboutWhenOneReadingFails() {
    when(model.ask(any(), any(), any(), any(), any())).thenReturn(page("sign", "knight"))
        .thenThrow(new IllegalStateException("down"));

    assertThat(reader.read(JPEG)).containsExactly(new ReadWord("sign", true),
        new ReadWord("knight", true));
  }

  @Test
  void failsOnlyWhenBothReadingsDo() {
    answers("sorry");
    assertThatThrownBy(() -> reader.read(JPEG)).isInstanceOf(ResponseStatusException.class)
        .hasMessageContaining("could not be read");
  }

  @Test
  void pageThatIsMostlyGuessworkIsNotRead() {
    answers(page("sign?", "gnome?", "knight"));

    assertThat(reader.read(JPEG)).isEmpty();
  }

  @Test
  void onlyPhotosAreSentToTheModel() {
    assertThatThrownBy(() -> reader.read("%PDF-1.7 something".getBytes()))
        .isInstanceOf(ResponseStatusException.class).hasMessageContaining("JPEG");
  }
}
