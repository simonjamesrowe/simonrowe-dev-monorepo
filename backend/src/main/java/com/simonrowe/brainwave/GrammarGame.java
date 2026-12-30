package com.simonrowe.brainwave;

import java.time.Clock;
import org.springframework.stereotype.Service;

/** Grammar for the child who is playing. */
@Service
public class GrammarGame extends SkillGame {

  public GrammarGame(final BrainwaveMongo mongo, final PlayService play, final Points points,
      final Clock clock) {
    super(Course.GRAMMAR, mongo, play, points, clock);
  }
}
