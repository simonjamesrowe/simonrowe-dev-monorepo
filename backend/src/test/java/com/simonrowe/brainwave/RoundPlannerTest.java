package com.simonrowe.brainwave;

import static org.assertj.core.api.Assertions.assertThat;

import com.simonrowe.brainwave.Round.Item;
import com.simonrowe.brainwave.RoundPlanner.Focus;
import com.simonrowe.brainwave.RoundPlanner.Known;
import com.simonrowe.brainwave.RoundPlanner.Why;
import com.simonrowe.brainwave.Sticker.State;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

class RoundPlannerTest {

  private static final LocalDate TODAY = LocalDate.of(2027, 1, 11);
  private static final Instant NOW = Instant.parse("2027-01-11T16:00:00Z");

  @Test
  void schoolWordsComeFirstThenMissesThenTheListThenExtras() {
    final Known known = known(List.of("knight"), List.of("eight"), List.of("signal"),
        sticker("missed", State.NEED, TODAY.toString(), null, 1));

    assertThat(RoundPlanner.plan(known, Focus.NEXT, 8)).containsExactly(
        new Item("knight", Why.SCHOOL), new Item("missed", Why.AGAIN),
        new Item("eight", Why.LIST), new Item("signal", Why.EXTRA));
  }

  @Test
  void schoolWordRightTodayWaitsUntilTomorrow() {
    final Sticker right = sticker("knight", State.GOT, "2027-01-25", TODAY.toString(), 1);
    final Known known = known(List.of("knight", "gnome"), List.of("eight"), List.of(), right);

    assertThat(RoundPlanner.plan(known, Focus.NEXT, 2)).extracting(Item::wordId)
        .containsExactly("gnome", "eight");
  }

  @Test
  void roundIsNeverEmptyWhenEverythingIsFinished() {
    final Known known = known(List.of(), List.of("old", "older"), List.of(),
        sticker("old", State.SHINY, "2027-03-01", "2027-01-10", 1),
        sticker("older", State.SHINY, "2027-03-01", "2027-01-09", 9));

    assertThat(RoundPlanner.plan(known, Focus.NEXT, 8)).containsExactly(
        new Item("older", Why.KEEP), new Item("old", Why.KEEP));
    assertThat(RoundPlanner.plan(known, Focus.NEW, 8)).hasSize(2);
  }

  @Test
  void askingForNewWordsStartsWithExtras() {
    final Known known = known(List.of("knight"), List.of("eight"), List.of("signal", "sign"));

    assertThat(RoundPlanner.plan(known, Focus.NEW, 3)).extracting(Item::wordId)
        .containsExactly("signal", "sign", "knight");
  }

  @Test
  void testMixesWordsMetWithWordsNotMetAndRepeatsNone() {
    final List<String> list = Arrays.asList("abcdefghijklmnopqrstuvwxyz".split(""));
    final Sticker[] met = list.subList(0, 12).stream()
        .map(word -> sticker(word, State.GOT, "2027-02-01", "2027-01-05", 3))
        .toArray(Sticker[]::new);
    final Known known = known(List.of(), list, List.of(), met);

    final List<Item> test = RoundPlanner.test(known, 20, new Random(1));

    assertThat(test).hasSize(20).extracting(Item::wordId).doesNotHaveDuplicates();
    assertThat(test).filteredOn(item -> item.why() == Why.KEEP).hasSizeBetween(6, 12);
  }

  @Test
  void stickerTurnsShinyOnlyAfterTwoWeeksAndIsNeverTakenAway() {
    Sticker sticker = Sticker.needed("f", "c", "w", NOW).after(true, TODAY, NOW, "1");
    assertThat(sticker.state()).isEqualTo(State.GOT);
    assertThat(sticker.dueOn()).isEqualTo("2027-01-25");

    sticker = sticker.after(true, TODAY.plusDays(13), NOW, "2");
    assertThat(sticker.state()).as("a day early").isEqualTo(State.GOT);

    final Sticker missed = sticker.after(false, TODAY.plusDays(14), NOW, "3");
    assertThat(missed.state()).as("a miss takes nothing away").isEqualTo(State.GOT);
    assertThat(missed.dueOn()).isEqualTo("2027-01-26");
    assertThat(missed.after(true, TODAY.plusDays(15), NOW, "4").dueOn())
        .as("the two weeks start again").isEqualTo("2027-02-09");

    final Sticker shiny = sticker.after(true, TODAY.plusDays(14), NOW, "3");
    assertThat(shiny.state()).isEqualTo(State.SHINY);
    assertThat(shiny.after(false, TODAY.plusDays(60), NOW, "5").state()).isEqualTo(State.SHINY);
  }

  private static Known known(final List<String> school, final List<String> list,
      final List<String> extras, final Sticker... stickers) {
    final Map<String, Sticker> held = new LinkedHashMap<>();
    for (final Sticker sticker : stickers) {
      held.put(sticker.wordId(), sticker);
    }
    return new Known(TODAY, school, list, extras, held);
  }

  private static Sticker sticker(final String word, final State state, final String due,
      final String lastRight, final int daysAgo) {
    final Instant seen = NOW.minusSeconds(86_400L * daysAgo);
    return new Sticker("c:" + word, "f", "c", word, state, null, due, lastRight, 0, seen, seen,
        null);
  }
}
