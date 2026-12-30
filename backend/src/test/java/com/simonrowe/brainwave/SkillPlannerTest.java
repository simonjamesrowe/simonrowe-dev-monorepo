package com.simonrowe.brainwave;

import static org.assertj.core.api.Assertions.assertThat;

import com.simonrowe.brainwave.SkillRound.Item;
import com.simonrowe.brainwave.Sticker.State;
import com.simonrowe.brainwave.skills.Skill;
import com.simonrowe.brainwave.skills.Skills;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class SkillPlannerTest {

  private static final LocalDate TODAY = LocalDate.parse("2027-01-11");
  private static final List<Skill> YEAR_6 = Skills.maths(6);

  private final Map<String, SkillProgress> known = new HashMap<>();

  private void met(final Skill skill, final String dueOn, final int daysAgo) {
    known.put(skill.key(), new SkillProgress("pip:" + skill.key(), "f", "pip", skill.key(),
        State.GOT, List.of(), "2027-01-01", dueOn,
        Instant.parse("2027-01-11T10:00:00Z").minusSeconds(86400L * daysAgo), "a"));
  }

  private List<Item> practice(final Skill chosen) {
    return SkillPlanner.practice(YEAR_6, known, Set.of(), chosen, TODAY, new Random(1));
  }

  @Test
  void firstRoundTakesTheStartOfThreeDifferentStrands() {
    final List<Skill> first = SkillPlanner.mixture(YEAR_6, known, TODAY);
    assertThat(first).hasSize(3).extracting(Skill::strand).doesNotHaveDuplicates();
    assertThat(practice(null)).hasSize(6);
  }

  @Test
  void twoSkillsToGoOverLeaveRoomForNewOne() {
    YEAR_6.subList(0, 5).forEach(skill -> met(skill, "2027-01-10", 1));
    final List<Skill> chosen = SkillPlanner.mixture(YEAR_6, known, TODAY);
    assertThat(chosen).hasSize(3);
    assertThat(chosen.stream().filter(skill -> known.containsKey(skill.key()))).hasSize(2);
  }

  @Test
  void whenEverythingIsKnownTheOneSeenLongestAgoComesRound() {
    for (int index = 0; index < YEAR_6.size(); index++) {
      met(YEAR_6.get(index), "2027-03-01", index);
    }
    assertThat(SkillPlanner.mixture(YEAR_6, known, TODAY)).hasSize(3)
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
          .extracting(item -> item.question().inWords() + item.question().answer())
          .doesNotHaveDuplicates();
    }
  }

  @Test
  void testHasOneOfEachKindOfSum() {
    assertThat(SkillPlanner.test(YEAR_6, known, Set.of(), new Random(1))).extracting(Item::skill)
        .containsExactlyElementsOf(YEAR_6.stream().filter(Skill::tested).map(Skill::key)
            .toList());
  }

  @Test
  void questionAskedLatelyIsNotAskedAgainWhileThereAreOthers() {
    final Skill skill = Skills.grammar(6).getFirst();
    final Set<String> seen = new HashSet<>();
    for (int round = 0; round < 3; round++) {
      final List<Item> items = SkillPlanner.items(List.of(skill), known, seen, 3, new Random(7));
      assertThat(items).allSatisfy(item ->
          assertThat(seen.add(item.question().inWords())).isTrue());
    }
    // Everything there is has been asked, which must not stop the game or repeat within a round.
    final Random random = new Random(7);
    Stream.generate(() -> skill.ask(random, false).inWords()).limit(2000).forEach(seen::add);
    assertThat(SkillPlanner.items(List.of(skill), known, seen, 6, random)).hasSize(6)
        .extracting(item -> item.question().inWords()).doesNotHaveDuplicates();
  }
}
