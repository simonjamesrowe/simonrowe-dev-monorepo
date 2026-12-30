package com.simonrowe.brainwave;

import java.time.Clock;
import org.springframework.stereotype.Service;

/** Maths for the child who is playing. */
@Service
public class MathsGame extends SkillGame {

  public MathsGame(final BrainwaveMongo mongo, final PlayService play, final Points points,
      final Clock clock) {
    super(Course.MATHS, mongo, play, points, clock);
  }
}
