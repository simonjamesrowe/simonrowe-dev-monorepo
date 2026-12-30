package com.simonrowe.brainwave;

import static org.assertj.core.api.Assertions.assertThat;

import com.simonrowe.brainwave.MathsRound.Item;
import com.simonrowe.brainwave.Sticker.State;
import com.simonrowe.brainwave.maths.Skill;
import com.simonrowe.brainwave.maths.Skills;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

class MathsPlannerTest {

  private static final LocalDate TODAY = LocalDate.parse("2027-01-11");
  private static final List<Skill> YEAR_6 = Skills.in(6);

  private final Map<String, MathsProgress> known = new HashMap<>();

  private void met(final Skill skill, final String dueOn, final int daysAgo) {
    known.put(skill.key(), new MathsProgress("pip:" + skill.key(), "f", "pip", skill.key(),
        State.GOT, List.of(), "2027-01-01", dueOn,
        Instant.parse("2027-01-11T10:00:00Z").minusSeconds(86400L * daysAgo), "a"));
  }

  private List<Item> practice(final Skill chosen) {
    return MathsPlanner.practice(YEAR_6, known, chosen, TODAY, new Random(1));
  }

  @Test
  void firstRoundTakesTheStartOfThreeDifferentStrands() {
    final List<Skill> first = MathsPlanner.mixture(YEAR_6, known, TODAY);
    assertThat(first).hasSize(3).extracting(Skill::strand).doesNotHaveDuplicates();
    assertThat(practice(null)).hasSize(6);
  }

  @Test
  void twoSkillsToGoOverLeaveRoomForNewOne() {
    YEAR_6.subList(0, 5).forEach(skill -> met(skill, "2027-01-10", 1));
    final List<Skill> chosen = MathsPlanner.mixture(YEAR_6, known, TODAY);
    assertThat(chosen).hasSize(3);
    assertThat(chosen.stream().filter(skill -> known.containsKey(skill.key()))).hasSize(2);
  }

  @Test
  void whenEverythingIsKnownTheOneSeenLongestAgoComesRound() {
    for (int index = 0; index < YEAR_6.size(); index++) {
      met(YEAR_6.get(index), "2027-03-01", index);
    }
    assertThat(MathsPlanner.mixture(YEAR_6, known, TODAY)).hasSize(3)
        .contains(YEAR_6.getLast());
  }

  @Test
  void notepadQuestionsComeTogetherAtTheEnd() {
    for (int seed = 0; seed < 50; seed++) {
      YEAR_6.subList(0, seed % YEAR_6.size()).forEach(skill -> met(skill, "2027-03-01", 1));
      final List<Boolean> paper = practice(null).stream()
          .map(item -> Skills.named(item.skill()).notepad()).toList();
      assertThat(paper).isSorted();
    }
  }

  @Test
  void roundNeverAsksTheSameQuestionTwice() {
    for (final Skill skill : YEAR_6) {
      assertThat(practice(skill)).hasSize(6)
          .extracting(item -> item.question().text() + item.question().answer())
          .doesNotHaveDuplicates();
    }
  }

  @Test
  void testHasOneOfEachKindOfSum() {
    assertThat(MathsPlanner.test(YEAR_6, known, new Random(1))).extracting(Item::skill)
        .containsExactlyElementsOf(YEAR_6.stream().filter(Skill::arithmetic).map(Skill::key)
            .toList());
  }
}
