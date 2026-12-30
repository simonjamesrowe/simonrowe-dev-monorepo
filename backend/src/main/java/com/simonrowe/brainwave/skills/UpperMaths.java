package com.simonrowe.brainwave.skills;

import static com.simonrowe.brainwave.skills.SkillQuestion.choice;
import static com.simonrowe.brainwave.skills.SkillQuestion.fraction;
import static com.simonrowe.brainwave.skills.SkillQuestion.number;
import static com.simonrowe.brainwave.skills.Skill.head;
import static com.simonrowe.brainwave.skills.Skill.notepad;
import static com.simonrowe.brainwave.skills.Written.digits;

import com.simonrowe.brainwave.skills.Picture.Kind;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** Year 6 of the National Curriculum, which is what the SATs papers ask about. */
final class UpperMaths {

  private static final String NUMBERS = "Numbers";
  private static final String CALCULATING = "Calculating";
  private static final String FRACTIONS = "Fractions, decimals and percentages";
  private static final String RATIO = "Ratio and algebra";
  private static final String MEASURING = "Measuring";
  private static final String SHAPE = "Shapes and charts";

  static final List<Skill> SKILLS = List.of(
      head("y6-digits", NUMBERS, "Numbers up to 10 million", UpperMaths::place),
      head("y6-round", NUMBERS, "Rounding", UpperMaths::rounding),
      head("y6-negative", NUMBERS, "Numbers below zero", UpperMaths::negative),
      head("y6-factors", NUMBERS, "Factors, multiples and primes", UpperMaths::factors),
      notepad("y6-long-multiply", CALCULATING, "Long multiplication", UpperMaths::longMultiply)
          .inTest(),
      notepad("y6-short-divide", CALCULATING, "Short division", UpperMaths::shortDivide)
          .inTest(),
      notepad("y6-long-divide", CALCULATING, "Long division", UpperMaths::longDivide).inTest(),
      notepad("y6-remainders", CALCULATING, "What to do with what is left over",
          UpperMaths::remainders),
      notepad("y6-decimals", CALCULATING, "Add and subtract decimals", UpperMaths::decimals)
          .inTest(),
      head("y6-order", CALCULATING, "Which part comes first?", UpperMaths::order).inTest(),
      notepad("y6-stories", CALCULATING, "Problems with more than one step",
          UpperMaths::stories),
      head("y6-simplify", FRACTIONS, "Simplest form", UpperMaths::simplify),
      notepad("y6-compare", FRACTIONS, "Compare fractions", UpperMaths::compare),
      notepad("y6-fraction-add", FRACTIONS, "Add and subtract fractions",
          UpperMaths::addFractions).inTest(),
      head("y6-fraction-multiply", FRACTIONS, "Multiply fractions", UpperMaths::timesFractions)
          .inTest(),
      head("y6-fraction-divide", FRACTIONS, "Divide a fraction", UpperMaths::divideFraction)
          .inTest(),
      head("y6-shift", FRACTIONS, "Multiply and divide by 10, 100 and 1,000", UpperMaths::shift)
          .inTest(),
      notepad("y6-decimal-times", FRACTIONS, "Multiply a decimal", UpperMaths::decimalTimes)
          .inTest(),
      head("y6-same", FRACTIONS, "Fractions, decimals and percentages that match",
          UpperMaths::same),
      notepad("y6-percent", FRACTIONS, "A percentage of an amount", UpperMaths::percent)
          .inTest(),
      notepad("y6-ratio", RATIO, "Ratio and recipes", UpperMaths::ratio),
      head("y6-scale", RATIO, "Scale", UpperMaths::scale),
      head("y6-formula", RATIO, "Use a formula", UpperMaths::formula),
      notepad("y6-equation", RATIO, "Find the letter", UpperMaths::equation),
      head("y6-sequence", RATIO, "Sequences", UpperMaths::sequence),
      head("y6-units", MEASURING, "Change the units", UpperMaths::units),
      notepad("y6-area", MEASURING, "Area of triangles and parallelograms", UpperMaths::area),
      notepad("y6-volume", MEASURING, "Volume", UpperMaths::volume),
      notepad("y6-angles", SHAPE, "Find the missing angle", UpperMaths::angles),
      head("y6-circle", SHAPE, "Parts of a circle", UpperMaths::circle),
      head("y6-grid", SHAPE, "Coordinates", UpperMaths::grid),
      notepad("y6-mean", SHAPE, "The mean", UpperMaths::mean),
      notepad("y6-pie", SHAPE, "Read a pie chart", UpperMaths::pie));

  private static final List<Integer> PRIMES = List.of(11, 13, 17, 19, 23, 29, 31, 37, 41, 43, 47);
  /** They look as if they might be prime. */
  private static final List<Integer> NOT_PRIMES =
      List.of(9, 15, 21, 25, 27, 33, 35, 39, 45, 49, 51, 57);

  private UpperMaths() {
  }

  private static SkillQuestion place(final Dice dice, final boolean harder) {
    final int millions = dice.from(1, 9);
    final int rest = dice.from(20, 999) * 1000 + dice.from(1, 999);
    final int number = millions * 1_000_000 + rest;
    if (dice.either()) {
      return number("Write this number in digits: %s.".formatted(Written.words(number)), number)
          .how("Write the millions, then three digits for the thousands, then three more.",
              "%d million, %d thousand and %d.".formatted(millions, rest / 1000, rest % 1000),
              "Fill any gaps with 0: %s".formatted(digits(number)));
    }
    final List<Integer> chosen = dice.shuffled(List.of(1, 2, 3, 4, 5, 6, 7, 8, 9)).subList(0, 7);
    final int made = chosen.stream().reduce(0, (sum, digit) -> sum * 10 + digit);
    final int index = dice.from(0, harder ? 5 : 3);
    final long worth = chosen.get(index) * Math.round(Math.pow(10, 6 - index));
    final List<String> places = List.of("millions", "hundred thousands", "ten thousands",
        "thousands", "hundreds", "tens");
    return number("What is the value of the %d in %s?".formatted(chosen.get(index), digits(made)),
        worth)
        .how("Start from the right: ones, tens, hundreds, thousands…",
            "The %d is in the %s place.".formatted(chosen.get(index), places.get(index)),
            "It is worth %s.".formatted(digits(worth)));
  }

  private static SkillQuestion rounding(final Dice dice, final boolean harder) {
    final int size = harder ? dice.one(10_000, 100_000, 1_000_000)
        : dice.one(100, 1000, 10_000);
    final int number = dice.from(size + 1, Math.min(size * 90, 9_499_999), found ->
        found % size != 0 && found % (size / 10) != 0);
    final int down = number / size * size;
    final boolean up = number - down >= size / 2;
    final int answer = up ? down + size : down;
    return number("Round %s to the nearest %s.".formatted(digits(number), digits(size)), answer)
        .how("Which two multiples of %s is it between?".formatted(digits(size)),
            "It is between %s and %s.".formatted(digits(down), digits(down + size)),
            "Halfway is %s, so it rounds %s.".formatted(digits(down + size / 2),
                up ? "up" : "down"));
  }

  private static SkillQuestion negative(final Dice dice, final boolean harder) {
    final int below = dice.from(2, 14);
    if (dice.either()) {
      final int above = dice.from(2, 17);
      return number("It is −%d°C in Oslo and %d°C in London. How many degrees warmer is London?"
          .formatted(below, above), below + above).in("°C")
          .how("Count up to zero first, then carry on.",
              "−%d up to 0 is %d.".formatted(below, below),
              "0 up to %d is %d.".formatted(above, above),
              "%d + %d = %d".formatted(below, above, below + above));
    }
    final int start = harder ? -dice.from(1, 9) : dice.from(1, 9);
    final int change = dice.from(Math.max(start, 0) + 1, Math.max(start, 0) + 12);
    final int answer = start - change;
    return number("%s − %d = ?".formatted(digits(start), change), answer)
        .how("Picture a number line. Which way are you going?",
            start > 0 ? "%d takes you down to 0, and there are %d more to go."
                .formatted(start, -answer) : "You are already below 0, so go %d further down."
                .formatted(change),
            "%s − %d = %s".formatted(digits(start), change, digits(answer)));
  }

  private static SkillQuestion factors(final Dice dice, final boolean harder) {
    return switch (dice.from(0, 2)) {
      case 0 -> {
        final int prime = dice.shuffled(PRIMES).getFirst();
        final List<String> all = new ArrayList<>(List.of("" + prime));
        dice.shuffled(NOT_PRIMES).subList(0, 3).forEach(other -> all.add("" + other));
        yield choice("Which of these is a prime number?", "" + prime, dice.shuffled(all))
            .how("A prime has only two factors: 1 and itself. Try dividing by 2, 3, 5 and 7.",
                all.stream().skip(1).map(Integer::parseInt).map(other -> {
                  final int factor = IntStream.of(3, 5, 7).filter(by -> other % by == 0)
                      .findFirst().orElseThrow();
                  return "%d = %d × %d".formatted(other, factor, other / factor);
                }).collect(Collectors.joining(", ")) + ".",
                "Nothing but 1 and %d goes into %d.".formatted(prime, prime));
      }
      case 1 -> {
        final int shared = dice.from(3, harder ? 12 : 9);
        final List<Integer> pair = dice.one(List.of(2, 3), List.of(3, 4), List.of(2, 5),
            List.of(3, 5), List.of(4, 5));
        final int first = shared * pair.get(0);
        final int second = shared * pair.get(1);
        yield number("What is the highest common factor of %d and %d?".formatted(first, second),
            shared)
            .how("List the factors of %d. Which is the biggest that also goes into %d?"
                    .formatted(first, second),
                "%d = %d × %d and %d = %d × %d".formatted(first, shared, pair.get(0), second,
                    shared, pair.get(1)),
                "Nothing bigger than %d goes into both.".formatted(shared));
      }
      default -> {
        final List<Integer> pair = dice.one(List.of(4, 6), List.of(6, 8), List.of(6, 9),
            List.of(8, 12), List.of(5, 7), List.of(10, 15), List.of(3, 7), List.of(9, 12));
        final int bigger = pair.get(1);
        final int answer = IntStream.iterate(bigger, next -> next + bigger)
            .filter(next -> next % pair.get(0) == 0).findFirst().orElseThrow();
        yield number("What is the lowest common multiple of %d and %d?".formatted(pair.get(0),
            bigger), answer)
            .how("Count up in %ds. Which is the first in the %d times table?".formatted(bigger,
                    pair.get(0)),
                "%s.".formatted(IntStream.rangeClosed(1, answer / bigger)
                    .mapToObj(times -> "" + times * bigger).collect(Collectors.joining(", "))),
                "%d is the first that is also %d × %d.".formatted(answer, pair.get(0),
                    answer / pair.get(0)));
      }
    };
  }

  private static SkillQuestion longMultiply(final Dice dice, final boolean harder) {
    final int number = harder ? dice.from(1203, 6897) : dice.from(123, 897);
    final int by = dice.from(13, 78, found -> found % 10 > 1);
    return number("%s × %d = ?".formatted(digits(number), by), (long) number * by)
        .how("Multiply by the %d, then by the %d. Put a 0 first in the second row."
                .formatted(by % 10, by / 10 * 10),
            "%s × %d = %s".formatted(digits(number), by % 10, digits((long) number * (by % 10))),
            "%s × %d = %s".formatted(digits(number), by / 10 * 10,
                digits((long) number * (by / 10 * 10))),
            "Add them together: %s".formatted(digits((long) number * by)))
        .laidOut(Working.longTimes(number, by));
  }

  private static SkillQuestion shortDivide(final Dice dice, final boolean harder) {
    final int by = dice.from(3, 9);
    final int answer = harder ? dice.from(612, 1487) : dice.from(123, 987);
    final int number = by * answer;
    return number("%s ÷ %d = ?".formatted(digits(number), by), answer)
        .how("How many %ds are in the first digit? Carry what is left to the next one."
                .formatted(by),
            "The small number in front of each digit is what was left over.",
            "Check: %s × %d = %s".formatted(digits(answer), by, digits(number)))
        .laidOut(Working.divide(number, by));
  }

  private static SkillQuestion longDivide(final Dice dice, final boolean harder) {
    final int by = dice.from(harder ? 23 : 12, harder ? 47 : 26, found -> found % 10 != 0);
    final int answer = harder ? dice.from(113, 9987 / by) : dice.from(12, 989 / by);
    final int number = by * answer;
    return number("%s ÷ %d = ?".formatted(digits(number), by), answer)
        .how("Write out the first few in the %d times table to help you.".formatted(by),
            "%d times table: %s…".formatted(by, IntStream.rangeClosed(1, 9)
                .mapToObj(times -> "" + times * by).collect(Collectors.joining(", "))),
            "Take away the nearest one each time, then bring down the next digit.",
            "Check: %s × %d = %s".formatted(digits(answer), by, digits(number)))
        .laidOut(Working.longDivide(number, by));
  }

  private static SkillQuestion remainders(final Dice dice, final boolean harder) {
    final int each = harder ? dice.from(12, 16) : dice.from(6, 9);
    final int full = dice.from(12, 28);
    final int left = dice.from(1, each - 1);
    final int number = each * full + left;
    final String sum = "%d ÷ %d = %d remainder %d".formatted(number, each, full, left);
    final SkillQuestion asked = switch (dice.from(0, 2)) {
      case 0 -> number("""
          %d children go on a trip. Each minibus takes %d. How many minibuses are \
          needed?""".formatted(number, each), full + 1)
          .how("Can anybody be left behind?", sum,
              "Whoever is left over needs a minibus too, so round up to %d."
                  .formatted(full + 1));
      case 1 -> number("""
          A baker has %d rolls and packs them in bags of %d. How many full bags \
          is that?""".formatted(number, each), full)
          .how("Does a bag that is not full count?", sum,
              "What is left over does not fill a bag, so it is %d.".formatted(full));
      default -> number("""
          %d pencils are shared between %d classes. Each class gets as many as \
          possible. How many pencils are left over?""".formatted(number, each), left)
          .how("The question asks about the remainder.", sum,
              "So the answer is %d.".formatted(left));
    };
    return asked.laidOut(each < 10 ? Working.divide(number, each)
        : Working.longDivide(number, each));
  }

  private static SkillQuestion decimals(final Dice dice, final boolean harder) {
    final int places = harder ? 3 : 2;
    final int unit = harder ? 1000 : 100;
    final int first = dice.from(12 * unit, 60 * unit, found -> found % 10 != 0);
    final int second = harder || dice.either() ? dice.from(20, 99, found -> found % 10 != 0)
        * unit / 10 : dice.from(2 * unit, 10 * unit, found -> found % 10 != 0);
    final Amount left = Amount.of(first, unit);
    final Amount right = Amount.of(second, unit);
    final boolean adding = dice.either();
    final Amount answer = adding ? left.plus(right) : left.minus(right);
    return number("%s %s %s = ?".formatted(left.asDecimal(), adding ? "+" : "−",
        right.asDecimal()), answer)
        .how("Line up the decimal points, one under the other.",
            "Fill any gaps on the right with 0, then %s as usual."
                .formatted(adding ? "add" : "take away"),
            "Put the point in the answer under the others.")
        .laidOut(adding ? Working.add(places, first, second)
            : Working.subtract(places, first, second));
  }

  private static SkillQuestion order(final Dice dice, final boolean harder) {
    final int a = dice.from(2, 9);
    final int b = dice.from(2, 9);
    final int c = dice.from(2, 9);
    final int d = dice.from(2, 9);
    return switch (dice.from(0, harder ? 4 : 2)) {
      case 0 -> number("%d + %d × %d = ?".formatted(a, b, c), a + b * c)
          .how("Multiplying comes before adding.", "%d × %d = %d".formatted(b, c, b * c),
              "%d + %d = %d".formatted(a, b * c, a + b * c));
      case 1 -> number("(%d + %d) × %d = ?".formatted(a, b, c), (long) (a + b) * c)
          .how("Do the part in brackets first.", "%d + %d = %d".formatted(a, b, a + b),
              "%d × %d = %d".formatted(a + b, c, (a + b) * c));
      case 2 -> number("%d − %d ÷ %d = ?".formatted(c + a, b * c, b), a)
          .how("Dividing comes before taking away.", "%d ÷ %d = %d".formatted(b * c, b, c),
              "%d − %d = %d".formatted(c + a, c, a));
      case 3 -> number("%d² + %d × %d = ?".formatted(a, b, 10), a * a + b * 10L)
          .how("Do the square first, then multiply, then add.",
              "%d² means %d × %d = %d".formatted(a, a, a, a * a),
              "%d × 10 = %d".formatted(b, b * 10),
              "%d + %d = %d".formatted(a * a, b * 10, a * a + b * 10));
      default -> number("%d × (%d − %d) + %d = ?".formatted(a, b + c, c, d), a * b + (long) d)
          .how("Brackets, then multiply, then add.", "%d − %d = %d".formatted(b + c, c, b),
              "%d × %d = %d".formatted(a, b, a * b),
              "%d + %d = %d".formatted(a * b, d, a * b + d));
    };
  }

  private static SkillQuestion stories(final Dice dice, final boolean harder) {
    return switch (dice.from(0, 2)) {
      case 0 -> {
        final int adult = dice.from(17, 29) * 50;
        final int child = dice.from(8, 15) * 50;
        final int children = dice.from(2, 4);
        final int total = 2 * adult + children * child;
        final int pay = (total / 1000 + 1) * 1000;
        yield number("""
            A cinema ticket is %s for an adult and %s for a child. How much change is \
            there from %s for 2 adults and %d children?""".formatted(pounds(adult),
                pounds(child), pounds(pay), children), Amount.of(pay - total, 100)).pounds()
            .how("Work out the adults, then the children, then the total.",
                "2 × %s = %s".formatted(pounds(adult), pounds(2 * adult)),
                "%d × %s = %s".formatted(children, pounds(child), pounds(children * child)),
                "Altogether that is %s.".formatted(pounds(total)),
                "%s − %s = %s".formatted(pounds(pay), pounds(total), pounds(pay - total)));
      }
      case 1 -> {
        final int week = dice.from(12, 45);
        final int saved = dice.from(18, 95);
        final int weeks = dice.from(6, 12);
        final int cost = saved + week * weeks;
        yield number("""
            Otter has £%d and wants a bike that costs £%d. Otter saves £%d every week. \
            How many weeks will it take?""".formatted(saved, cost, week), weeks)
            .in("weeks")
            .how("How much more is needed?",
                "%d − %d = %d still to save.".formatted(cost, saved, week * weeks),
                "%d ÷ %d = %d".formatted(week * weeks, week, weeks));
      }
      default -> {
        final int rows = dice.from(14, 28);
        final int seats = dice.from(16, 34);
        final int empty = dice.from(27, 118);
        final int taken = rows * seats - empty;
        yield number("""
            A theatre has %d rows of %d seats. %d seats are empty. How many people are \
            there?""".formatted(rows, seats, empty), taken)
            .how("How many seats are there altogether?",
                "%d × %d = %d seats.".formatted(rows, seats, rows * seats),
                "%d − %d = %d".formatted(rows * seats, empty, taken))
            .laidOut(Working.longTimes(rows, seats));
      }
    };
  }

  private static String pounds(final int pence) {
    return pence % 100 == 0 ? "£%d".formatted(pence / 100)
        : "£%d.%02d".formatted(pence / 100, pence % 100);
  }

  /** A fraction that goes no simpler. */
  private static int[] simple(final Dice dice, final int most) {
    final int bottom = dice.from(3, most);
    return new int[] {dice.from(1, bottom - 1, top -> shared(top, bottom) == 1), bottom};
  }

  private static int shared(final int one, final int other) {
    return other == 0 ? one : shared(other, one % other);
  }

  private static SkillQuestion simplify(final Dice dice, final boolean harder) {
    final int[] simple = simple(dice, harder ? 12 : 8);
    final int by = dice.from(2, harder ? 12 : 9);
    final int top = simple[0] * by;
    final int bottom = simple[1] * by;
    return fraction("Write {%d/%d} in its simplest form.".formatted(top, bottom),
        Amount.of(top, bottom)).inSimplestForm()
        .how("What is the biggest number that goes into both?",
            "%d goes into both.".formatted(by),
            "%d ÷ %d = %d".formatted(top, by, simple[0]),
            "%d ÷ %d = %d".formatted(bottom, by, simple[1]));
  }

  private static SkillQuestion compare(final Dice dice, final boolean harder) {
    final int common = harder ? dice.one(24, 36, 60) : dice.one(12, 24, 20);
    final List<Integer> bottoms = dice.shuffled(IntStream.rangeClosed(3, 12)
        .filter(bottom -> common % bottom == 0).boxed().toList());
    final List<Integer> worth = new ArrayList<>();
    final List<String> all = new ArrayList<>();
    for (final int bottom : bottoms) {
      final int top = dice.from(1, bottom - 1);
      final int size = top * common / bottom;
      if (all.size() < 3 && !worth.contains(size) && shared(top, bottom) == 1) {
        worth.add(size);
        all.add("{%d/%d}".formatted(top, bottom));
      }
    }
    if (all.size() < 3) {
      return compare(dice, harder);
    }
    final boolean biggest = dice.either();
    final int answer = worth.indexOf(
        worth.stream().sorted().toList().get(biggest ? 2 : 0));
    return choice("Which fraction is the %s?".formatted(biggest ? "biggest" : "smallest"),
        all.get(answer), all)
        .how("Change them all so they have the same number on the bottom. Try %d."
                .formatted(common),
            IntStream.range(0, 3).mapToObj(index ->
                "%s = {%d/%d}".formatted(all.get(index), worth.get(index), common))
                .collect(Collectors.joining(", ")),
            "Now compare the tops. %s is the %s.".formatted(all.get(answer),
                biggest ? "biggest" : "smallest"));
  }

  private static SkillQuestion addFractions(final Dice dice, final boolean harder) {
    final int[] first = simple(dice, harder ? 9 : 6);
    int[] second = simple(dice, harder ? 9 : 6);
    while (second[1] == first[1]) {
      second = simple(dice, harder ? 9 : 6);
    }
    final int common = first[1] * second[1] / shared(first[1], second[1]);
    final int left = first[0] * common / first[1];
    final int right = second[0] * common / second[1];
    if (left == right) {
      return addFractions(dice, harder);
    }
    final int whole = harder ? dice.from(1, 3) : 0;
    final boolean adding = dice.either();
    final boolean swap = !adding && whole == 0 && left < right;
    final int[] one = swap ? second : first;
    final int[] other = swap ? first : second;
    final int start = (swap ? right : left) + whole * common;
    final int change = swap ? left : right;
    final int result = adding ? start + change : start - change;
    final String sign = adding ? "+" : "−";
    final Amount answer = Amount.of(result, common);
    final String lead = whole == 0 ? "" : whole + " ";
    final List<String> steps = new ArrayList<>();
    steps.add("Both bottoms go into %d.".formatted(common));
    if (whole > 0) {
      steps.add("%d {%d/%d} is the same as {%d/%d}.".formatted(whole, one[0], one[1],
          whole * one[1] + one[0], one[1]));
    }
    steps.add("{%d/%d} %s {%d/%d} = {%d/%d}".formatted(start, common, sign, change, common,
        result, common));
    if (!answer.asFraction().equals("{%d/%d}".formatted(result, common))) {
      steps.add("That is the same as %s.".formatted(answer.asFraction()));
    }
    return fraction("%s{%d/%d} %s {%d/%d} = ?".formatted(lead, one[0], one[1], sign, other[0],
        other[1]), answer)
        .how("Make the bottoms the same before you %s.".formatted(adding ? "add" : "take away"),
            steps.toArray(String[]::new));
  }

  private static SkillQuestion timesFractions(final Dice dice, final boolean harder) {
    final int[] first = simple(dice, harder ? 9 : 6);
    final int[] second = simple(dice, harder ? 9 : 6);
    final int top = first[0] * second[0];
    final int bottom = first[1] * second[1];
    final Amount answer = Amount.of(top, bottom);
    final List<String> steps = new ArrayList<>(List.of(
        "Tops: %d × %d = %d".formatted(first[0], second[0], top),
        "Bottoms: %d × %d = %d".formatted(first[1], second[1], bottom)));
    if (answer.bottom().intValue() != bottom) {
      steps.add("{%d/%d} is the same as %s.".formatted(top, bottom, answer.asFraction()));
    }
    return fraction("{%d/%d} × {%d/%d} = ?".formatted(first[0], first[1], second[0], second[1]),
        answer)
        .how("Multiply the tops together, then the bottoms.", steps.toArray(String[]::new));
  }

  private static SkillQuestion divideFraction(final Dice dice, final boolean harder) {
    final int[] first = simple(dice, harder ? 9 : 6);
    final int by = dice.from(2, harder ? 9 : 5);
    final int bottom = first[1] * by;
    final Amount answer = Amount.of(first[0], bottom);
    final List<String> steps = new ArrayList<>(List.of(
        "%d × %d = %d goes on the bottom.".formatted(first[1], by, bottom),
        "So it is {%d/%d}.".formatted(first[0], bottom)));
    if (answer.bottom().intValue() != bottom) {
      steps.add("That is the same as %s.".formatted(answer.asFraction()));
    }
    return fraction("{%d/%d} ÷ %d = ?".formatted(first[0], first[1], by), answer)
        .how("Cutting each piece into %d makes the pieces smaller. Multiply the bottom by %d."
            .formatted(by, by), steps.toArray(String[]::new));
  }

  private static SkillQuestion shift(final Dice dice, final boolean harder) {
    final int by = dice.one(10, 100, 1000);
    final int zeros = Integer.toString(by).length() - 1;
    final boolean times = dice.either();
    final Amount number = Amount.of(dice.from(21, harder ? 9987 : 987, found -> found % 10 != 0),
        times ? dice.one(10, 100, 1000) : dice.one(1, 10));
    final Amount answer = times ? number.times(Amount.of(by)) : number.over(Amount.of(by));
    final String sum = "%s %s %s = ".formatted(number.asDecimal(), times ? "×" : "÷", digits(by));
    return number(sum + "?", answer)
        .how("%s has %d %s. How far does each digit move?".formatted(digits(by), zeros,
                zeros == 1 ? "zero" : "zeros"),
            "Every digit moves %d %s to the %s.".formatted(zeros, zeros == 1 ? "place" : "places",
                times ? "left" : "right"),
            sum + answer.asDecimal());
  }

  private static SkillQuestion decimalTimes(final Dice dice, final boolean harder) {
    final int places = harder ? 2 : dice.from(1, 2);
    final int unit = places == 1 ? 10 : 100;
    final int number = dice.from(harder ? 1100 : 12, harder ? 4800 : 960,
        found -> found % 10 != 0 && found > unit);
    final int by = dice.from(3, 9);
    final Amount decimal = Amount.of(number, unit);
    final Amount answer = Amount.of((long) number * by, unit);
    return number("%s × %d = ?".formatted(decimal.asDecimal(), by), answer)
        .how("Multiply as if there were no point: %s × %d.".formatted(digits(number), by),
            "%s × %d = %s".formatted(digits(number), by, digits((long) number * by)),
            "%s has %d %s after the point, so the answer is %s.".formatted(decimal.asDecimal(),
                places, places == 1 ? "digit" : "digits", answer.asDecimal()))
        .laidOut(Working.times(places, number, by));
  }

  private static SkillQuestion same(final Dice dice, final boolean harder) {
    final int bottom = harder ? dice.one(20, 25, 50, 8) : dice.one(2, 4, 5, 10, 100);
    final int top = dice.from(1, bottom - 1, found -> shared(found, bottom) == 1);
    final Amount amount = Amount.of(top, bottom);
    final String decimal = amount.asDecimal();
    if (bottom != 8 && dice.either()) {
      final Amount percent = amount.times(Amount.of(100));
      return number("Write {%d/%d} as a percentage.".formatted(top, bottom), percent).in("%")
          .how("Percent means out of 100. What is {%d/%d} out of 100?".formatted(top, bottom),
              "{%d/%d} = {%s/100}".formatted(top, bottom, percent.asDecimal()),
              "So it is %s%%.".formatted(percent.asDecimal()));
    }
    if (dice.either()) {
      return number("Write {%d/%d} as a decimal.".formatted(top, bottom), amount)
          .how(bottom == 8 ? "{1/8} is half of {1/4}, so it is 0.125."
                  : "Change it to tenths or hundredths first.",
              bottom == 8 ? "%d × 0.125 = %s".formatted(top, decimal)
                  : "{%d/%d} = {%s/100}".formatted(top, bottom,
                      amount.times(Amount.of(100)).asDecimal()),
              "So it is %s.".formatted(decimal));
    }
    final int places = decimal.length() - 2;
    final int under = places == 1 ? 10 : places == 2 ? 100 : 1000;
    return fraction("Write %s as a fraction in its simplest form.".formatted(decimal), amount)
        .inSimplestForm()
        .how("Is the last digit tenths, hundredths or thousandths?",
            "%s = {%s/%d}".formatted(decimal, amount.times(Amount.of(under)).top(), under),
            "In its simplest form that is {%d/%d}.".formatted(top, bottom));
  }

  private static SkillQuestion percent(final Dice dice, final boolean harder) {
    final int percent = harder ? dice.one(15, 35, 45, 60, 65, 85) : dice.one(5, 20, 25, 30, 40);
    final int number = dice.from(3, harder ? 48 : 24) * 20;
    final int ten = number / 10;
    final int answer = number * percent / 100;
    final int tens = percent / 10;
    final List<String> steps = new ArrayList<>(List.of("10%% of %d is %d.".formatted(number,
        ten)));
    if (percent == 25) {
      steps.set(0, "25%% is a quarter: %d ÷ 4 = %d".formatted(number, answer));
    } else {
      if (tens > 0) {
        steps.add("%d%% is %d × %d = %d.".formatted(tens * 10, tens, ten, tens * ten));
      }
      if (percent % 10 == 5) {
        steps.add("5%% is half of 10%%, which is %d.".formatted(ten / 2));
      }
      if (tens > 0 && percent % 10 == 5) {
        steps.add("%d + %d = %d".formatted(tens * ten, ten / 2, answer));
      }
    }
    return number("%d%% of %d = ?".formatted(percent, number), answer)
        .how(percent == 25 ? "What fraction is 25%?" : "Find 10% first.",
            steps.toArray(String[]::new));
  }

  private static SkillQuestion ratio(final Dice dice, final boolean harder) {
    final int first = dice.from(2, 5);
    final int second = dice.from(1, 7, found -> shared(found, first) == 1);
    final int each = dice.from(3, harder ? 14 : 8);
    if (dice.either()) {
      final int total = (first + second) * each;
      return number("""
          Beads are red and blue in the ratio %d:%d. There are %d beads. How many are \
          red?""".formatted(first, second, total), first * each)
          .how("How many parts are there altogether?",
              "%d + %d = %d parts.".formatted(first, second, first + second),
              "%d ÷ %d = %d in each part.".formatted(total, first + second, each),
              "%d × %d = %d red.".formatted(first, each, first * each));
    }
    final int serves = dice.one(4, 6);
    final int people = serves * dice.from(2, 4) + (harder ? serves / 2 : 0);
    final int grams = dice.from(6, 18) * serves * 5;
    return number("A recipe for %d people uses %d g of flour. How much is needed for %d people?"
        .formatted(serves, grams, people), grams / serves * people).in("g")
        .how("How much is it for one person?",
            "%d ÷ %d = %d g each.".formatted(grams, serves, grams / serves),
            "%d × %d = %d g".formatted(grams / serves, people, grams / serves * people));
  }

  private static SkillQuestion scale(final Dice dice, final boolean harder) {
    final int real = harder ? dice.one(4, 6, 8) : dice.one(2, 5, 10);
    final int map = dice.from(3, 12);
    if (dice.either()) {
      return number("""
          On a map, 1 cm is %d km. Two towns are %d cm apart on the map. How far apart \
          are they really?""".formatted(real, map), real * map).in("km")
          .how("Each centimetre stands for %d km.".formatted(real),
              "%d × %d = %d km".formatted(map, real, real * map));
    }
    return number("""
        On a map, 1 cm is %d km. Two villages are %d km apart. How far apart are they \
        on the map?""".formatted(real, real * map), map).in("cm")
        .how("How many lots of %d km is that?".formatted(real),
            "%d ÷ %d = %d cm".formatted(real * map, real, map));
  }

  private static SkillQuestion formula(final Dice dice, final boolean harder) {
    final int each = dice.from(2, 9);
    final int extra = dice.from(3, 15);
    final int value = dice.from(3, 12);
    if (harder && dice.either()) {
      final int other = dice.from(2, 9);
      return number("a = %d and b = %d. What is %da + 2b?".formatted(value, other, each),
          each * value + 2L * other)
          .how("%da means %d × a.".formatted(each, each),
              "%d × %d = %d".formatted(each, value, each * value),
              "2 × %d = %d".formatted(other, 2 * other),
              "%d + %d = %d".formatted(each * value, 2 * other, each * value + 2 * other));
    }
    return number("A taxi costs £%d plus £%d for each mile. How much is a trip of %d miles?"
        .formatted(extra, each, value), each * value + (long) extra).pounds()
        .how("Work out the miles first. The £%d is added once.".formatted(extra),
            "%d × %d = %d".formatted(value, each, value * each),
            "%d + %d = %d".formatted(value * each, extra, value * each + extra));
  }

  private static SkillQuestion equation(final Dice dice, final boolean harder) {
    final String letter = dice.one("n", "y", "k", "t");
    final int answer = dice.from(harder ? 6 : 3, harder ? 24 : 12);
    final int times = dice.from(2, 9);
    final int add = dice.from(3, 19);
    final boolean plus = dice.either();
    final int product = times * answer;
    final int total = plus ? product + add : product - add;
    if (total <= 0) {
      return equation(dice, harder);
    }
    return number("%d%s %s %d = %d. What is %s?".formatted(times, letter, plus ? "+" : "−", add,
        total, letter), answer)
        .how("Undo the %s first.".formatted(plus ? "adding" : "taking away"),
            "%d %s %d = %d, so %d%s = %d".formatted(total, plus ? "−" : "+", add, product, times,
                letter, product),
            "%d ÷ %d = %d".formatted(product, times, answer));
  }

  private static SkillQuestion sequence(final Dice dice, final boolean harder) {
    final int step = dice.from(3, 12);
    final int start = dice.from(2, 20);
    if (harder && dice.either()) {
      final int place = dice.from(10, 20);
      final int before = dice.from(1, 9);
      return number("""
          The rule is %dn + %d, where n is the position. What is number %d in the \
          sequence?""".formatted(step, before, place), step * place + (long) before)
          .how("Put %d in place of n.".formatted(place),
              "%d × %d = %d".formatted(step, place, step * place),
              "%d + %d = %d".formatted(step * place, before, step * place + before));
    }
    final boolean down = dice.either();
    final int change = down ? -step : step;
    final int first = down ? start + step : start;
    final int last = first + 3 * change;
    return number("What comes next? %s, …".formatted(IntStream.range(0, 4)
        .mapToObj(index -> digits(first + (long) index * change))
        .collect(Collectors.joining(", "))), last + (long) change)
        .how("What is the difference each time?",
            "It goes %s by %d each time.".formatted(down ? "down" : "up", step),
            "%s %s %d = %s".formatted(digits(last), down ? "−" : "+", step,
                digits(last + change)));
  }

  private static SkillQuestion units(final Dice dice, final boolean harder) {
    if (dice.from(0, 3) == 0) {
      final int by = dice.from(2, harder ? 12 : 6);
      final boolean miles = dice.either();
      return number("5 miles is about 8 km. About how many %s is %d %s?".formatted(
          miles ? "km" : "miles", by * (miles ? 5 : 8), miles ? "miles" : "km"),
          by * (miles ? 8L : 5L)).in(miles ? "km" : "miles")
          .how("How many lots of %s is it?".formatted(miles ? "5 miles" : "8 km"),
              "%d ÷ %d = %d".formatted(by * (miles ? 5 : 8), miles ? 5 : 8, by),
              "%d × %d = %d".formatted(by, miles ? 8 : 5, by * (miles ? 8 : 5)));
    }
    final List<String> pair = dice.one(List.of("kg", "g", "1000"), List.of("km", "m", "1000"),
        List.of("litres", "ml", "1000"), List.of("m", "cm", "100"));
    final int size = Integer.parseInt(pair.get(2));
    final Amount big = Amount.of(dice.from(12, harder ? 987 : 98, found -> found % 10 != 0),
        harder ? 100 : 10);
    final Amount small = big.times(Amount.of(size));
    final boolean down = dice.either();
    final String from = down ? pair.get(0) : pair.get(1);
    final String to = down ? pair.get(1) : pair.get(0);
    final Amount given = down ? big : small;
    final Amount answer = down ? small : big;
    return number("How many %s is %s %s?".formatted(to, given.asDecimal(), from), answer).in(to)
        .how("There are %s %s in 1 %s.".formatted(digits(size), pair.get(1),
                pair.get(0).replace("litres", "litre")),
            "Going to %s units, so %s by %s.".formatted(down ? "smaller" : "bigger",
                down ? "multiply" : "divide", digits(size)),
            "%s %s %s = %s".formatted(given.asDecimal(), down ? "×" : "÷", digits(size),
                answer.asDecimal()));
  }

  private static SkillQuestion area(final Dice dice, final boolean harder) {
    final int high = dice.from(4, harder ? 18 : 11);
    final int wide = dice.from(high, high * 2, found -> found * high % 2 == 0);
    final boolean triangle = dice.either();
    final String shape = triangle ? "triangle" : "parallelogram";
    final int box = wide * high;
    final List<String> steps = new ArrayList<>(List.of("%d × %d = %d".formatted(wide, high,
        box)));
    if (triangle) {
      steps.add("%d ÷ 2 = %d".formatted(box, box / 2));
    }
    return number("What is the area of this %s?".formatted(shape), triangle ? box / 2 : box)
        .in("cm²")
        .showing(new Picture(triangle ? Kind.TRIANGLE : Kind.PARALLELOGRAM, List.of(wide, high),
            List.of(wide + " cm", high + " cm"), "A %s. The base is %d cm and the height is %d cm."
            .formatted(shape, wide, high)))
        .how(triangle ? "A triangle is half of a rectangle with the same base and height."
                : "Cut the end off and slide it across. It makes a rectangle.",
            steps.toArray(String[]::new));
  }

  private static SkillQuestion volume(final Dice dice, final boolean harder) {
    final int longest = dice.from(6, harder ? 16 : 10);
    final int wide = dice.from(3, 6);
    final int high = dice.from(3, 6);
    final int base = longest * wide;
    final boolean missing = harder && dice.either();
    final Picture picture = new Picture(Kind.CUBOID, List.of(longest, wide, high),
        List.of(longest + " cm", wide + " cm", missing ? "?" : high + " cm"),
        "A box %d cm long, %d cm wide and %s high.".formatted(longest, wide,
            missing ? "an unknown distance" : high + " cm"));
    if (missing) {
      return number("The volume of this box is %d cm³. How high is it?".formatted(base * high),
          high).in("cm").showing(picture)
          .how("Length × width × height = volume. Which one is missing?",
              "%d × %d = %d".formatted(longest, wide, base),
              "%d ÷ %d = %d".formatted(base * high, base, high));
    }
    return number("What is the volume of this box?", base * high).in("cm³").showing(picture)
        .how("Multiply the length, the width and the height.",
            "%d × %d = %d".formatted(longest, wide, base),
            "%d × %d = %d".formatted(base, high, base * high));
  }

  private static SkillQuestion angles(final Dice dice, final boolean harder) {
    final int first = dice.from(34, 78);
    final int second = dice.from(34, 78);
    return switch (dice.from(0, 3)) {
      case 0 -> missingAngle("angles on a straight line", 180, Kind.LINE_ANGLES,
          harder ? List.of(first, second) : List.of(first));
      case 1 -> missingAngle("angles in a triangle", 180, Kind.TRIANGLE_ANGLES,
          List.of(first, second));
      case 2 -> missingAngle("angles around a point", 360, Kind.POINT_ANGLES,
          List.of(first + 50, second + 40));
      default -> number("Two straight lines cross. What is angle x?", first).in("°")
          .showing(new Picture(Kind.CROSSED_ANGLES, List.of(first, 180 - first, first,
              180 - first), List.of(first + "°", "", "x", ""),
              "Two lines crossing. Angle x is opposite an angle of %d degrees.".formatted(first)))
          .how("Look at the angle opposite x.",
              "Opposite angles are equal, so x is %d°.".formatted(first));
    };
  }

  private static SkillQuestion missingAngle(final String rule, final int total, final Kind kind,
      final List<Integer> known) {
    final int sum = known.stream().mapToInt(Integer::intValue).sum();
    final List<Integer> all = new ArrayList<>(known);
    all.add(total - sum);
    final List<String> labels = new ArrayList<>(known.stream().map(size -> size + "°").toList());
    labels.add("x");
    final List<String> steps = new ArrayList<>();
    steps.add("%s add up to %d°.".formatted(rule.substring(0, 1).toUpperCase(Locale.UK)
        + rule.substring(1), total));
    if (known.size() > 1) {
      steps.add("%d + %d = %d".formatted(known.get(0), known.get(1), sum));
    }
    steps.add("%d − %d = %d".formatted(total, sum, total - sum));
    return number("What is angle x?", total - sum).in("°")
        .showing(new Picture(kind, all, labels, "The %s are %s and x.".formatted(rule,
            known.stream().map(size -> size + " degrees").collect(Collectors.joining(", ")))))
        .how("What do %s add up to?".formatted(rule), steps.toArray(String[]::new));
  }

  private static SkillQuestion circle(final Dice dice, final boolean harder) {
    final int radius = dice.from(3, harder ? 48 : 15);
    return switch (dice.from(0, 2)) {
      case 0 -> number("The radius of a circle is %d cm. What is its diameter?".formatted(radius),
          radius * 2).in("cm")
          .how("The diameter goes all the way across.",
              "The diameter is 2 × the radius.", "2 × %d = %d".formatted(radius, radius * 2));
      case 1 -> number("The diameter of a circle is %d cm. What is its radius?"
          .formatted(radius * 2), radius).in("cm")
          .how("The radius goes from the middle to the edge.",
              "The radius is half the diameter.", "%d ÷ 2 = %d".formatted(radius * 2, radius));
      default -> {
        final int part = dice.from(0, 2);
        final List<String> names = List.of("Radius", "Diameter", "Circumference");
        final String meaning = List.of("from the middle to the edge",
            "from edge to edge, through the middle", "all the way round the outside").get(part);
        yield choice("What do we call the distance %s of a circle?".formatted(meaning),
            names.get(part), names)
            .how("“Circum” is Latin for “around”. “Dia” is Greek for “across”.",
                "The %s is the distance %s.".formatted(
                    names.get(part).toLowerCase(Locale.UK), meaning));
      }
    };
  }

  private static SkillQuestion grid(final Dice dice, final boolean harder) {
    final int across = dice.from(1, 6) * (dice.either() ? 1 : -1);
    final int up = dice.from(1, 6, found -> found != Math.abs(across)) * (dice.either() ? 1 : -1);
    final String answer = point(across, up);
    final Picture picture = new Picture(Kind.GRID, List.of(across, up), List.of(),
        "A grid. The point is %d %s and %d %s from the middle.".formatted(Math.abs(across),
            across > 0 ? "right" : "left", Math.abs(up), up > 0 ? "up" : "down"));
    if (dice.either()) {
      final boolean sideways = dice.either();
      final String reflected = sideways ? point(-across, up) : point(across, -up);
      return choice("The point is reflected in the %s axis. Where does it land?"
          .formatted(sideways ? "y (up and down)" : "x (side to side)"), reflected,
          dice.shuffled(List.of(answer, point(-across, up), point(across, -up),
              point(-across, -up))))
          .showing(picture)
          .how("The axis is a mirror. Which number changes sign?",
              "The point starts at %s.".formatted(answer),
              "Its mirror image is just as far away on the other side, at %s."
                  .formatted(reflected));
    }
    return choice("Where is the point?", answer, dice.shuffled(List.of(answer,
        point(up, across), point(-across, up), point(across, -up))))
        .showing(picture)
        .how("Go along first, then up or down.",
            "Along: %s. Up or down: %s.".formatted(digits(across), digits(up)),
            "So it is at %s.".formatted(answer));
  }

  private static String point(final int across, final int up) {
    return "(%s, %s)".formatted(digits(across), digits(up));
  }

  private static SkillQuestion mean(final Dice dice, final boolean harder) {
    final int count = harder ? 5 : 4;
    final int mean = dice.from(6, harder ? 30 : 15);
    final List<Integer> all = new ArrayList<>();
    for (int index = 1; index < count; index++) {
      all.add(mean + dice.from(-5, 5));
    }
    final int last = mean * count - all.stream().mapToInt(Integer::intValue).sum();
    if (last < 1 || last > mean * 2) {
      return mean(dice, harder);
    }
    all.add(last);
    final String listed = all.stream().map(String::valueOf).collect(Collectors.joining(", "));
    return number("What is the mean of these numbers? %s".formatted(listed), mean)
        .how("Add them all up, then share the total equally.",
            "%s = %d".formatted(listed.replace(", ", " + "), mean * count),
            "%d ÷ %d = %d".formatted(mean * count, count, mean));
  }

  private static SkillQuestion pie(final Dice dice, final boolean harder) {
    final int each = dice.from(harder ? 6 : 2, harder ? 15 : 9);
    final List<Integer> slices = harder ? dice.one(List.of(180, 90, 60, 30),
        List.of(120, 120, 90, 30), List.of(150, 90, 90, 30))
        : dice.one(List.of(180, 90, 90), List.of(180, 120, 60), List.of(90, 90, 180));
    final List<String> names = dice.shuffled(List.of("Swimming", "Football", "Tennis", "Dance"))
        .subList(0, slices.size());
    final int total = each * 12;
    final int chosen = dice.from(0, slices.size() - 1);
    final int degrees = slices.get(chosen);
    final Amount part = Amount.of(degrees, 360);
    final int answer = total * degrees / 360;
    final Picture picture = new Picture(Kind.PIE, slices, names,
        "A pie chart. " + IntStream.range(0, names.size()).mapToObj(index -> "%s is %d degrees."
            .formatted(names.get(index), slices.get(index))).collect(Collectors.joining(" ")));
    final String asked = names.get(chosen).toLowerCase(Locale.UK);
    return number("%d children chose a favourite sport. How many chose %s?".formatted(total,
        asked), answer).showing(picture)
        .how("The whole circle is 360°. What fraction of it is the slice?",
            "%d° out of 360° is %s.".formatted(degrees, part.asFraction()),
            "%s of %d is %d.".formatted(part.asFraction(), total, answer));
  }
}
