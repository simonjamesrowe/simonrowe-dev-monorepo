package com.simonrowe.brainwave;

import com.simonrowe.brainwave.skills.SkillQuestion;
import java.time.Instant;
import java.util.List;
import org.springframework.data.annotation.Id;

/**
 * The maths or grammar round a child is playing now. Like a {@link Round} there is one per child,
 * but each {@link Course} keeps its own, so that one of every subject can be half done. The
 * questions are kept in it, answers and all, because they are made up on the spot.
 */
public record SkillRound(@Id String childId, String roundId, Round.Kind kind, List<Item> items,
    int position, Instant startedAt) {

  /** One question and the skill it practises. */
  public record Item(String skill, SkillQuestion question) {
  }

  public boolean finished() {
    return position >= items.size();
  }
}
