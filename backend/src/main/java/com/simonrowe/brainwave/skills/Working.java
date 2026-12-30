package com.simonrowe.brainwave.skills;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Sets out the written methods as they are taught, one digit to a square, for a child to hold
 * against their own notepad. Everything is lines of evenly spaced text, so it can be read, copied
 * and tested as text.
 *
 * <p>Decimals are passed as whole numbers with how many places they have: 3.45 is 345 with 2.
 */
final class Working {

  private static final int SQUARE = 3;

  private Working() {
  }

  /** Column addition, with what is carried written small underneath. */
  static String add(final int places, final long... numbers) {
    long total = 0;
    for (final long number : numbers) {
      total += number;
    }
    final int width = width(places, total);
    final List<String> lines = new ArrayList<>();
    for (int index = 0; index < numbers.length; index++) {
      lines.add(line(index == numbers.length - 1 ? "+" : "", squares(numbers[index], places),
          width));
    }
    lines.add(rule(width));
    lines.add(line("", squares(total, places), width));
    final List<String> carried = new ArrayList<>();
    long carry = 0;
    for (long unit = 1; unit <= total; unit *= 10) {
      carried.addFirst(carry == 0 ? "" : "" + carry);
      long column = carry;
      for (final long number : numbers) {
        column += number / unit % 10;
      }
      carry = column / 10;
    }
    return finish(lines, line("", point(carried, places, ""), width));
  }

  /** Column subtraction. Any column that had to change is written above as it became. */
  static String subtract(final int places, final long from, final long take) {
    final int width = width(places, from);
    final List<String> changed = new ArrayList<>();
    int borrowed = 0;
    for (long unit = 1; unit <= from; unit *= 10) {
      final int above = (int) (from / unit % 10);
      final int below = (int) (take / unit % 10);
      int now = above - borrowed;
      borrowed = now < below ? 1 : 0;
      now += 10 * borrowed;
      changed.addFirst(now == above ? "" : "" + now);
    }
    final List<String> lines = new ArrayList<>();
    lines.add(line("", point(changed, places, ""), width));
    lines.add(line("", squares(from, places), width));
    lines.add(line("−", squares(take, places), width));
    lines.add(rule(width));
    lines.add(line("", squares(from - take, places), width));
    return String.join("\n", lines.getFirst().isBlank() ? lines.subList(1, 5) : lines);
  }

  /** Short multiplication, with what is carried written small underneath. */
  static String times(final int places, final long number, final int by) {
    final int width = width(places, number * by);
    final List<String> lines = new ArrayList<>();
    lines.add(line("", squares(number, places), width));
    lines.add(line("×", List.of("" + by), width));
    lines.add(rule(width));
    lines.add(line("", squares(number * by, places), width));
    final List<String> carried = new ArrayList<>();
    long carry = 0;
    for (long unit = 1; unit <= number * by; unit *= 10) {
      carried.addFirst(carry == 0 ? "" : "" + carry);
      carry = (number / unit % 10 * by + carry) / 10;
    }
    return finish(lines, line("", point(carried, places, ""), width));
  }

  /** Long multiplication by a two-digit number: the ones row, the tens row, then the total. */
  static String longTimes(final long number, final int by) {
    final long total = number * by;
    final int width = width(0, total);
    return String.join("\n", line("", squares(number, 0), width),
        line("×", squares(by, 0), width), rule(width),
        line("", squares(number * (by % 10), 0), width),
        line("+", squares(number * (by / 10 * 10), 0), width), rule(width),
        line("", squares(total, 0), width));
  }

  /** Short division, with each remainder written in front of the next digit. */
  static String divide(final long number, final int by) {
    final List<String> above = new ArrayList<>();
    final List<String> inside = new ArrayList<>();
    int left = 0;
    for (final String digit : squares(number, 0)) {
      final int now = left * 10 + Integer.parseInt(digit);
      above.add(above.stream().allMatch(String::isEmpty) && now < by ? "" : "" + now / by);
      inside.add(left == 0 ? digit : left + "" + digit);
      left = now % by;
    }
    final int width = inside.size() + 1;
    return String.join("\n", "  " + line("", above, width).stripTrailing(),
        " ".repeat(SQUARE + 1) + "┌" + "─".repeat(inside.size() * SQUARE),
        square("" + by) + " │" + row(inside));
  }

  /** Long division: each amount taken away, and what was left with the next digit brought down. */
  static String longDivide(final long number, final int by) {
    final List<String> digits = squares(number, 0);
    final List<String> above = new ArrayList<>();
    final List<String> below = new ArrayList<>();
    int left = 0;
    boolean started = false;
    for (int index = 0; index < digits.size(); index++) {
      final int now = left * 10 + Integer.parseInt(digits.get(index));
      if (started) {
        below.add(ending(now, index));
      }
      started = started || now >= by;
      above.add(started ? "" + now / by : "");
      left = now % by;
      if (now >= by) {
        below.add(ending(now - left, index) + "  −");
        below.add(" ".repeat(SQUARE + 2) + "─".repeat((index + 1) * SQUARE));
      }
    }
    final List<String> lines = new ArrayList<>();
    lines.add(" ".repeat(SQUARE + 2) + row(above));
    lines.add(" ".repeat(SQUARE + 1) + "┌" + "─".repeat(digits.size() * SQUARE));
    lines.add(square("" + by) + " │" + row(digits));
    lines.addAll(below);
    lines.add(ending(left, digits.size() - 1));
    return String.join("\n", lines);
  }

  /** A number under the division, its last digit under the one at the index. */
  private static String ending(final int number, final int index) {
    final List<String> digits = squares(number, 0);
    return " ".repeat(SQUARE + 2 + (index + 1 - digits.size()) * SQUARE) + row(digits);
  }

  /** One digit to a square, with the point in a square of its own. */
  private static List<String> squares(final long number, final int places) {
    final String digits = "%0" + (places + 1) + "d";
    final List<String> all = new ArrayList<>();
    for (final char digit : digits.formatted(number).toCharArray()) {
      all.add("" + digit);
    }
    return point(all, places, ".");
  }

  private static List<String> point(final List<String> squares, final int places,
      final String point) {
    final List<String> all = new ArrayList<>(squares);
    if (places > 0) {
      all.add(Math.max(0, all.size() - places), point);
    }
    return all;
  }

  /** Enough squares for the answer, and one in front for the sign. */
  private static int width(final int places, final long biggest) {
    return squares(biggest, places).size() + 1;
  }

  private static String line(final String sign, final List<String> squares, final int width) {
    final StringBuilder line = new StringBuilder(square(sign));
    for (int empty = squares.size() + 1; empty < width; empty++) {
      line.append(square(""));
    }
    squares.forEach(digit -> line.append(square(digit)));
    return line.toString();
  }

  private static String row(final List<String> squares) {
    return squares.stream().map(Working::square).collect(Collectors.joining());
  }

  private static String square(final String content) {
    return ("%" + SQUARE + "s").formatted(content);
  }

  private static String rule(final int width) {
    return "─".repeat(width * SQUARE);
  }

  private static String finish(final List<String> lines, final String carried) {
    return String.join("\n", lines) + (carried.isBlank() ? "" : "\n" + carried.stripTrailing());
  }
}
