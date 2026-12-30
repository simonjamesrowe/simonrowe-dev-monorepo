package com.simonrowe.brainwave.skills;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Numbers and times as they are written and said in England. */
final class Written {

  private static final List<String> SMALL = List.of("", "one", "two", "three", "four", "five",
      "six", "seven", "eight", "nine", "ten", "eleven", "twelve", "thirteen", "fourteen",
      "fifteen", "sixteen", "seventeen", "eighteen", "nineteen");
  private static final List<String> TENS = List.of("", "", "twenty", "thirty", "forty", "fifty",
      "sixty", "seventy", "eighty", "ninety");

  private Written() {
  }

  /** With commas: 3,461,205. */
  static String digits(final long number) {
    return Amount.properMinus(String.format(Locale.UK, "%,d", number));
  }

  /** In words, up to nine million: two thousand, three hundred and five. */
  static String words(final int number) {
    final List<String> parts = new ArrayList<>();
    if (number >= 1_000_000) {
      parts.add(hundreds(number / 1_000_000) + " million");
    }
    if (number % 1_000_000 >= 1000) {
      parts.add(hundreds(number % 1_000_000 / 1000) + " thousand");
    }
    final int rest = number % 1000;
    if (rest > 0) {
      parts.add(hundreds(rest));
    }
    return String.join(", ", parts)
        .transform(all -> number > 1000 && rest > 0 && rest < 100
            ? all.substring(0, all.lastIndexOf(", ")) + " and " + hundreds(rest) : all);
  }

  private static String hundreds(final int number) {
    final int rest = number % 100;
    final String tens = rest < 20 ? SMALL.get(rest)
        : TENS.get(rest / 10) + (rest % 10 == 0 ? "" : "-" + SMALL.get(rest % 10));
    if (number < 100) {
      return tens;
    }
    return SMALL.get(number / 100) + " hundred" + (rest == 0 ? "" : " and " + tens);
  }

  /** As it is said: twenty to four. */
  static String time(final int hour, final int minute) {
    final int next = hour % 12 + 1;
    return switch (minute) {
      case 0 -> SMALL.get(hour) + " o’clock";
      case 15 -> "quarter past " + SMALL.get(hour);
      case 30 -> "half past " + SMALL.get(hour);
      case 45 -> "quarter to " + SMALL.get(next);
      default -> minute < 30 ? minutes(minute) + " past " + SMALL.get(hour)
          : minutes(60 - minute) + " to " + SMALL.get(next);
    };
  }

  private static String minutes(final int count) {
    return hundreds(count) + (count % 5 == 0 ? "" : count == 1 ? " minute" : " minutes");
  }

  /** As it is written: 3:05. */
  static String clock(final int minutes) {
    return "%d:%02d".formatted((minutes / 60 + 11) % 12 + 1, minutes % 60);
  }
}
