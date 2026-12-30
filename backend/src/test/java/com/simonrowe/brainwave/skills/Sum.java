package com.simonrowe.brainwave.skills;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Works a written sum out from its text alone, to check the answers against. */
final class Sum {

  private static final Pattern PIECE = Pattern.compile(
      "\\d[\\d,]*(?:\\.\\d+)?(?: \\{\\d+/\\d+})?|\\{\\d+/\\d+}|[-−+×÷()²%]|of");
  private final ArrayDeque<String> pieces;

  private Sum(final List<String> pieces) {
    this.pieces = new ArrayDeque<>(pieces);
  }

  static Amount of(final String written) {
    final List<String> pieces = new ArrayList<>();
    final Matcher found = PIECE.matcher(written);
    while (found.find()) {
      pieces.add(found.group());
    }
    final Sum sum = new Sum(pieces);
    final Amount answer = sum.adding();
    if (!sum.pieces.isEmpty()) {
      throw new IllegalArgumentException(written);
    }
    return answer;
  }

  private boolean next(final String piece) {
    return piece.equals(pieces.peek()) && pieces.poll() != null;
  }

  private Amount adding() {
    Amount total = timesing();
    while (true) {
      if (next("+")) {
        total = total.plus(timesing());
      } else if (next("−")) {
        total = total.minus(timesing());
      } else {
        return total;
      }
    }
  }

  private Amount timesing() {
    Amount total = single();
    while (true) {
      if (next("×") || next("of")) {
        total = total.times(single());
      } else if (next("÷")) {
        total = total.over(single());
      } else {
        return total;
      }
    }
  }

  private Amount single() {
    if (next("(")) {
      final Amount inside = adding();
      next(")");
      return inside;
    }
    if (next("−")) {
      return Amount.of(0).minus(single());
    }
    final Amount read =
        Amount.read(pieces.poll().replace("{", "").replace("}", "")).orElseThrow();
    if (next("²")) {
      return read.times(read);
    }
    return next("%") ? read.over(Amount.of(100)) : read;
  }
}
