package com.simonrowe.brainwave;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.simonrowe.brainwave.WordBook.Candidate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** Checks the words that ship with the app, because nobody reads them all again after a change. */
class WordBookTest {

  private final WordBook book = new WordBook();
  private final WordWriter writer = new WordWriter(mock(BrainwaveModel.class), book);

  @Test
  void theStatutoryListsAreCompleteAndEverySentenceCanBeSpoken() {
    assertThat(book.statutory()).filteredOn(word -> word.band().equals(WordBook.LOWER))
        .hasSize(109);
    assertThat(book.statutory()).filteredOn(word -> word.band().equals(WordBook.UPPER))
        .hasSize(104);
    assertThat(book.statutory()).allSatisfy(word -> {
      assertThat(word.text()).contains(word.tricky());
      assertThat(writer.usable(word.text(), word.sentence())).as(word.sentence()).isTrue();
      assertThat(WordWriter.gapped(word.text(), word.sentence())).contains("_____");
    });
  }

  @Test
  void everyPatternHasPlentyOfWordsAndNoneIsHeldAlready() {
    for (final String band : List.of(WordBook.LOWER, WordBook.UPPER)) {
      assertThat(book.patterns(band)).isNotEmpty().allSatisfy(pattern -> {
        final List<Candidate> all = book.candidates(pattern, Set.of(), 500);
        assertThat(all).as(pattern.key()).hasSizeGreaterThan(5).allSatisfy(word -> {
          assertThat(book.blocked(word.word())).isFalse();
          assertThat(word.word()).contains(word.tricky());
        });
        final String first = all.getFirst().word();
        assertThat(book.candidates(pattern, Set.of(first), 500))
            .extracting(Candidate::word).doesNotContain(first);
      });
    }
  }

  @Test
  void theDictionaryIsBritish() {
    assertThat(book.known("colour")).isTrue();
    assertThat(book.known("realise")).isTrue();
    assertThat(book.known("color")).isFalse();
    assertThat(book.known("february")).isTrue();
    assertThat(book.known("sayed")).isFalse();
  }

  @Test
  void spellingsAreComparedWithoutCaseCurlyQuotesOrSpareSpaces() {
    assertThat(WordBook.normalise("  Didn’t ")).isEqualTo("didn't");
    assertThat(WordBook.spellable("co-operate")).isTrue();
    assertThat(WordBook.spellable("wh4t")).isFalse();
    assertThat(WordBook.spellable("")).isFalse();
  }

  @Test
  @Timeout(5)
  void veryLongInputIsRefusedQuickly() {
    final String long1 = "a".repeat(100_000);
    assertThat(WordBook.spellable(long1)).isFalse();
    assertThat(WordBook.spellable("a ".repeat(50_000))).isFalse();
    assertThat(writer.usable("a", "A " + "b, ".repeat(50_000))).isFalse();
    assertThat(book.blocked(long1)).isFalse();
  }
}
