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
import java.util.Map;
import java.util.stream.IntStream;

/** Year 3 of the National Curriculum. Times tables are left to the app the school uses. */
final class LowerMaths {

  private static final String NUMBERS = "Numbers";
  private static final String ADDING = "Adding and taking away";
  private static final String TIMES = "Times and sharing";
  private static final String FRACTIONS = "Fractions";
  private static final String MEASURING = "Money, time and measuring";
  private static final String SHAPE = "Shapes and charts";

  static final List<Skill> SKILLS = List.of(
      head("y3-count", NUMBERS, "Count in 4s, 8s, 50s and 100s", LowerMaths::count),
      head("y3-more-less", NUMBERS, "10 or 100 more or less", LowerMaths::moreOrLess),
      head("y3-digits", NUMBERS, "What each digit is worth", LowerMaths::digitWorth),
      head("y3-order", NUMBERS, "Biggest and smallest", LowerMaths::order),
      head("y3-words", NUMBERS, "Numbers in words", LowerMaths::words),
      head("y3-add-mental", ADDING, "Add and take away in your head", LowerMaths::mental)
          .inTest(),
      notepad("y3-add", ADDING, "Column adding", LowerMaths::add).inTest(),
      notepad("y3-subtract", ADDING, "Column taking away", LowerMaths::subtract).inTest(),
      notepad("y3-missing", ADDING, "Find the missing number", LowerMaths::missing),
      notepad("y3-add-story", ADDING, "Two-step stories", LowerMaths::addStory),
      head("y3-related", TIMES, "Use a times table you know", LowerMaths::related).inTest(),
      notepad("y3-multiply", TIMES, "Two digits times one", LowerMaths::multiply).inTest(),
      notepad("y3-divide", TIMES, "Dividing", LowerMaths::divide).inTest(),
      notepad("y3-times-story", TIMES, "Times and sharing stories", LowerMaths::timesStory),
      head("y3-shaded", FRACTIONS, "Fractions of a shape", LowerMaths::shaded),
      head("y3-tenths", FRACTIONS, "Tenths", LowerMaths::tenths),
      head("y3-equal", FRACTIONS, "Fractions that are the same", LowerMaths::equal),
      head("y3-compare", FRACTIONS, "Which fraction is bigger?", LowerMaths::compare),
      head("y3-fraction-add", FRACTIONS, "Add and take away fractions", LowerMaths::addFractions)
          .inTest(),
      notepad("y3-fraction-of", FRACTIONS, "A fraction of a number", LowerMaths::fractionOf)
          .inTest(),
      notepad("y3-money", MEASURING, "Money and change", LowerMaths::money),
      head("y3-clock", MEASURING, "Tell the time", LowerMaths::clock),
      notepad("y3-how-long", MEASURING, "How long did it take?", LowerMaths::howLong),
      head("y3-time-facts", MEASURING, "Seconds, minutes, days and months",
          LowerMaths::timeFacts),
      head("y3-units", MEASURING, "Centimetres, grams and millilitres", LowerMaths::units),
      notepad("y3-perimeter", MEASURING, "All the way round a shape", LowerMaths::perimeter),
      head("y3-angles", SHAPE, "Right angles and turns", LowerMaths::angles),
      head("y3-shapes", SHAPE, "Sides, faces, edges and corners", LowerMaths::shapes),
      head("y3-chart", SHAPE, "Read a bar chart", LowerMaths::chart));

  private static final List<String> MONTHS = List.of("January", "February", "March", "April",
      "May", "June", "July", "August", "September", "October", "November", "December");
  private static final List<Integer> MONTH_DAYS =
      List.of(31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31);
  /** Faces, edges and corners. */
  private static final Map<String, List<Integer>> SOLIDS = Map.of("cube", List.of(6, 12, 8),
      "cuboid", List.of(6, 12, 8), "triangular prism", List.of(5, 9, 6),
      "square-based pyramid", List.of(5, 8, 5));
  private static final Map<String, Integer> SIDES = Map.of("pentagon", 5, "hexagon", 6,
      "octagon", 8, "triangle", 3, "rectangle", 4);

  private LowerMaths() {
  }

  private static SkillQuestion count(final Dice dice, final boolean harder) {
    final int step = dice.one(4, 8, 50, 100);
    final int first = step * dice.from(0, step == 100 ? 6 : 8);
    final boolean back = harder && dice.either();
    final List<Integer> line = new ArrayList<>(
        IntStream.rangeClosed(0, 4).map(index -> first + index * step).boxed().toList());
    if (back) {
      line.sort((left, right) -> right - left);
    }
    final int last = line.get(3);
    final int next = line.get(4);
    return number("What comes next? %d, %d, %d, %d, …"
        .formatted(line.get(0), line.get(1), line.get(2), last), next)
        .how("Find how much it changes each time.",
            "It goes %s in %ds.".formatted(back ? "down" : "up", step),
            "%d %s %d = %d".formatted(last, back ? "−" : "+", step, next));
  }

  private static SkillQuestion moreOrLess(final Dice dice, final boolean harder) {
    final int step = dice.one(10, 100);
    final int number = dice.from(110, 890);
    final boolean more = dice.either();
    final int answer = more ? number + step : number - step;
    return number("What is %d %s than %d?".formatted(step, more ? "more" : "less", number),
        answer)
        .how(step == 100 ? "Only the hundreds digit changes."
                : "Look at the tens digit. Does it go past 9 or below 0?",
            "%d %s %d = %d".formatted(number, more ? "+" : "−", step, answer));
  }

  private static SkillQuestion digitWorth(final Dice dice, final boolean harder) {
    final List<Integer> chosen = dice.shuffled(List.of(1, 2, 3, 4, 5, 6, 7, 8, 9));
    final int hundreds = chosen.get(0) * 100;
    final int tens = chosen.get(1) * 10;
    final int ones = chosen.get(2);
    final int number = hundreds + tens + ones;
    final String split = "%d = %d + %d + %d".formatted(number, hundreds, tens, ones);
    if (harder && dice.either()) {
      return number("%d + ? + %d = %d".formatted(hundreds, ones, number), tens)
          .how("Split the number into hundreds, tens and ones.", split);
    }
    final int place = dice.from(0, 2);
    return number("What is the %d worth in %d?".formatted(chosen.get(place), number),
        List.of(hundreds, tens, ones).get(place))
        .how("Is it in the hundreds, the tens or the ones?", split);
  }

  private static SkillQuestion order(final Dice dice, final boolean harder) {
    final List<Integer> digits = dice.shuffled(List.of(1, 2, 3, 4, 5, 6, 7, 8, 9)).subList(0, 3);
    final int a = digits.get(0);
    final int b = digits.get(1);
    final int c = digits.get(2);
    final List<Integer> all = dice.shuffled(List.of(a * 100 + b * 10 + c, a * 100 + c * 10 + b,
        b * 100 + a * 10 + c, b * 100 + c * 10 + a, c * 100 + a * 10 + b,
        c * 100 + b * 10 + a)).subList(0, 4);
    final List<Integer> sorted = all.stream().sorted().toList();
    final boolean biggest = dice.either();
    return choice("Which number is the %s?".formatted(biggest ? "biggest" : "smallest"),
        "" + sorted.get(biggest ? 3 : 0), all.stream().map(String::valueOf).toList())
        .how("Look at the hundreds first. If they are the same, look at the tens.",
            "From smallest to biggest: %d, %d, %d, %d.".formatted(sorted.get(0), sorted.get(1),
                sorted.get(2), sorted.get(3)));
  }

  private static SkillQuestion words(final Dice dice, final boolean harder) {
    final int number = dice.either() ? dice.from(1, 9) * 100 + dice.from(1, 9)
        : dice.from(101, 999, found -> found % 100 != 0);
    return number("Write this number in digits: %s.".formatted(Written.words(number)), number)
        .how("How many hundreds? How many tens? If there are none, write 0.",
            "Hundreds: %d. Tens: %d. Ones: %d. That makes %d.".formatted(number / 100,
                number / 10 % 10, number % 10, number));
  }

  private static SkillQuestion mental(final Dice dice, final boolean harder) {
    final int unit = dice.one(1, 10, 100);
    final int change = dice.from(harder ? 4 : 2, 9) * unit;
    final boolean adding = dice.either();
    final int number = adding ? dice.from(105, Math.max(110, 990 - change))
        : dice.from(Math.min(change + 5, 985), 990);
    final int answer = adding ? number + change : number - change;
    return number("%d %s %d = ?".formatted(number, adding ? "+" : "−", change), answer)
        .how(unit == 1 ? "Go to the nearest ten first." : unit == 10
                ? "Think of the hundreds and tens together: %d tens.".formatted(number / 10)
                : "Only the hundreds change.",
            "%d %s %d = %d".formatted(number, adding ? "+" : "−", change, answer));
  }

  private static SkillQuestion add(final Dice dice, final boolean harder) {
    final int first = dice.from(125, 675, found -> found % 10 > 0);
    final int second = dice.from(harder ? 115 : 25, 965 - first, found ->
        first % 10 + found % 10 > 9 || first / 10 % 10 + found / 10 % 10 > 9);
    return number("%d + %d = ?".formatted(first, second), first + second)
        .how("Start with the ones. If a column makes 10 or more, carry the ten.",
            "Line up the ones, then add each column from the right.")
        .laidOut(Working.add(0, first, second));
  }

  private static SkillQuestion subtract(final Dice dice, final boolean harder) {
    final int from = dice.from(harder ? 400 : 230, 985, found -> found % 10 < 9);
    final int take = dice.from(harder ? 115 : 25, from - 40, found ->
        from % 10 < found % 10 || from / 10 % 10 < found / 10 % 10);
    return number("%d − %d = ?".formatted(from, take), from - take)
        .how("Start with the ones. If the top digit is too small, swap one from the next column.",
            "The small digits on top show what each column became after swapping.")
        .laidOut(Working.subtract(0, from, take));
  }

  private static SkillQuestion missing(final Dice dice, final boolean harder) {
    final int part = dice.from(115, 480);
    final int other = dice.from(125, 480);
    final int whole = part + other;
    return switch (dice.from(0, 2)) {
      case 0 -> number("? + %d = %d".formatted(part, whole), other)
          .how("Do the opposite: take away.", "%d − %d = %d".formatted(whole, part, other))
          .laidOut(Working.subtract(0, whole, part));
      case 1 -> number("%d − ? = %d".formatted(whole, part), other)
          .how("What is the gap between the two numbers?",
              "%d − %d = %d".formatted(whole, part, other))
          .laidOut(Working.subtract(0, whole, part));
      default -> number("? − %d = %d".formatted(part, other), whole)
          .how("Do the opposite: add.", "%d + %d = %d".formatted(other, part, whole))
          .laidOut(Working.add(0, other, part));
    };
  }

  private static SkillQuestion addStory(final Dice dice, final boolean harder) {
    final int first = dice.from(35, 185);
    final int second = dice.from(35, 185);
    if (dice.either()) {
      final int start = dice.from(first + second + 25, 640);
      return number(dice.one("""
          There are %d shells on the beach. Fox picks up %d and Owl picks up \
          %d. How many are left?""", """
          A library has %d books. %d are lent on Monday and %d \
          on Tuesday. How many are left?""").formatted(start, first, second),
          start - first - second)
          .how("Do it in two steps. What happens first?",
              "%d + %d = %d gone altogether.".formatted(first, second, first + second),
              "%d − %d = %d left.".formatted(start, first + second, start - first - second))
          .laidOut(Working.subtract(0, start, first + second));
    }
    final int more = first + second;
    return number(dice.one("""
        Hare has %d stickers. Frog has %d more than Hare. How many do they \
        have altogether?""", """
        A shop sells %d apples in the morning and %d more than that in \
        the afternoon. How many does it sell altogether?""").formatted(first, second),
        first + more)
        .how("Work out the second amount first.",
            "%d + %d = %d is the second amount.".formatted(first, second, more),
            "%d + %d = %d altogether.".formatted(first, more, first + more))
        .laidOut(Working.add(0, first, more));
  }

  private static SkillQuestion related(final Dice dice, final boolean harder) {
    final int table = dice.one(2, 3, 4, 5, 8);
    final int by = dice.from(2, 9);
    final int product = table * by;
    if (harder && dice.either()) {
      return number("%d ÷ %d = ?".formatted(product * 10, table), by * 10)
          .how("Start with %d ÷ %d.".formatted(product, table),
              "%d ÷ %d = %d".formatted(product, table, by),
              "10 times bigger: %d ÷ %d = %d".formatted(product * 10, table, by * 10));
    }
    return number("%d × %d = ?".formatted(table * 10, by), product * 10)
        .how("Start with %d × %d.".formatted(table, by),
            "%d × %d = %d".formatted(table, by, product),
            "10 times bigger: %d × %d = %d".formatted(table * 10, by, product * 10));
  }

  private static SkillQuestion multiply(final Dice dice, final boolean harder) {
    final int by = dice.one(3, 4, 5, 8);
    final int number = dice.from(harder ? 24 : 12, harder ? 98 : 39, found -> found % 10 != 0);
    return number("%d × %d = ?".formatted(number, by), number * by)
        .how("Split it: %d × %d and %d × %d.".formatted(number / 10 * 10, by, number % 10, by),
            "%d × %d = %d".formatted(number / 10 * 10, by, number / 10 * 10 * by),
            "%d × %d = %d".formatted(number % 10, by, number % 10 * by),
            "%d + %d = %d".formatted(number / 10 * 10 * by, number % 10 * by, number * by))
        .laidOut(Working.times(0, number, by));
  }

  private static SkillQuestion divide(final Dice dice, final boolean harder) {
    final int by = harder ? dice.one(3, 4, 8) : dice.one(2, 3, 4, 5);
    final int answer = dice.from(11, 99 / by, found -> found != 20 && found != 30);
    final int number = answer * by;
    final int left = number - 10 * by;
    return number("%d ÷ %d = ?".formatted(number, by), answer)
        .how("Take out 10 lots of %d first. What is left?".formatted(by),
            "10 × %d = %d, which leaves %d.".formatted(by, 10 * by, left),
            "%d ÷ %d = %d".formatted(left, by, answer - 10),
            "10 + %d = %d".formatted(answer - 10, answer))
        .laidOut(Working.divide(number, by));
  }

  private static SkillQuestion timesStory(final Dice dice, final boolean harder) {
    final int table = dice.one(3, 4, 5, 8);
    final int by = dice.from(11, harder ? 24 : 15);
    final int product = table * by;
    return switch (dice.from(0, 3)) {
      case 0 -> number("Pens come in packs of %d. Badger buys %d packs. How many pens is that?"
          .formatted(table, by), product)
          .how("It is the same number again and again, so multiply.",
              "%d × %d = %d".formatted(by, table, product))
          .laidOut(Working.times(0, by, table));
      case 1 -> number("A flower is %d cm tall. A tree is %d times as tall. How tall is the tree?"
          .formatted(by, table), product).in("cm")
          .how("“Times as tall” means multiply.", "%d × %d = %d".formatted(by, table, product))
          .laidOut(Working.times(0, by, table));
      case 2 -> number("%d children sit at tables of %d. How many tables are full?"
          .formatted(product, table), by)
          .how("Share them into groups of %d.".formatted(table),
              "%d ÷ %d = %d".formatted(product, table, by))
          .laidOut(Working.divide(product, table));
      default -> {
        final int hats = dice.from(3, 5);
        final int coats = dice.from(3, 8, found -> found != hats);
        yield number("""
            Robin has %d hats and %d scarves. How many different ways can Robin wear one \
            hat with one scarf?""".formatted(hats, coats), hats * coats)
            .how("Draw one hat. How many scarves can go with it?",
                "Each hat goes with %d scarves.".formatted(coats),
                "%d × %d = %d".formatted(hats, coats, hats * coats));
      }
    };
  }

  private static SkillQuestion shaded(final Dice dice, final boolean harder) {
    final int parts = harder ? dice.one(5, 6, 8, 10) : dice.one(2, 3, 4, 5);
    final int some = dice.from(1, parts - 1);
    return fraction("What fraction is shaded?", some, parts)
        .showing(new Picture(Kind.BAR, List.of(some, parts), List.of(),
            "A bar cut into %d equal parts. %d shaded.".formatted(parts, some)))
        .how("Count all the parts. That number goes on the bottom.",
            "There are %d equal parts, so %d goes on the bottom.".formatted(parts, parts),
            "%d shaded, so the fraction is {%d/%d}.".formatted(some, some, parts));
  }

  private static SkillQuestion tenths(final Dice dice, final boolean harder) {
    if (dice.either()) {
      final int number = dice.from(1, 9);
      return fraction("%d ÷ 10 = ? Write it as a fraction.".formatted(number), number, 10)
          .how("Share each one into 10 pieces. Each piece is {1/10}.",
              "%d shared into 10 is {%d/10}.".formatted(number, number));
    }
    final int start = dice.from(1, 5);
    return fraction("What comes next? {%d/10}, {%d/10}, {%d/10}, …"
        .formatted(start, start + 1, start + 2), start + 3, 10)
        .how("It goes up one tenth each time.",
            "{%d/10} + {1/10} = {%d/10}".formatted(start + 2, start + 3));
  }

  private static SkillQuestion equal(final Dice dice, final boolean harder) {
    final int bottom = dice.one(2, 3, 4, 5);
    final int top = harder && bottom > 2 ? bottom - 1 : 1;
    final int by = dice.from(2, bottom == 5 ? 2 : 4);
    return number("{%d/%d} = {?/%d}. What goes on top?".formatted(top, bottom, bottom * by),
        top * by)
        .how("What was the bottom multiplied by? Do the same to the top.",
            "%d × %d = %d, so do the same on top.".formatted(bottom, by, bottom * by),
            "%d × %d = %d".formatted(top, by, top * by));
  }

  private static SkillQuestion compare(final Dice dice, final boolean harder) {
    final boolean biggest = dice.either();
    final String word = biggest ? "biggest" : "smallest";
    if (harder && dice.either()) {
      final int bottom = dice.one(7, 8, 9, 10);
      final List<Integer> tops = dice.shuffled(IntStream.range(1, bottom).boxed().toList())
          .subList(0, 3);
      final int answer = tops.stream().sorted().toList().get(biggest ? 2 : 0);
      return choice("Which fraction is the %s?".formatted(word),
          "{%d/%d}".formatted(answer, bottom),
          tops.stream().map(top -> "{%d/%d}".formatted(top, bottom)).toList())
          .how("The parts are all the same size. Count how many there are.",
              "The bottoms are the same, so the %s top is the %s.".formatted(word, word));
    }
    final List<Integer> bottoms = dice.shuffled(List.of(2, 3, 4, 5, 6, 8, 10)).subList(0, 3);
    final int answer = bottoms.stream().sorted().toList().get(biggest ? 0 : 2);
    return choice("Which fraction is the %s?".formatted(word), "{1/%d}".formatted(answer),
        bottoms.stream().map("{1/%d}"::formatted).toList())
        .how("Think of a cake cut into more pieces. What happens to each piece?",
            "The more pieces, the smaller each one is.",
            "{1/%d} is the %s.".formatted(answer, word));
  }

  private static SkillQuestion addFractions(final Dice dice, final boolean harder) {
    final int bottom = harder ? dice.from(7, 12) : dice.from(5, 9);
    final int whole = dice.from(3, bottom - 1);
    final int part = dice.from(1, whole - 1);
    final boolean adding = dice.either();
    final int first = adding ? part : whole;
    final int second = whole - (adding ? part : 0) - (adding ? 0 : part);
    final int result = adding ? whole : part;
    final String sign = adding ? "+" : "−";
    return fraction("{%d/%d} %s {%d/%d} = ?".formatted(first, bottom, sign, second, bottom),
        result, bottom)
        .how("The pieces are the same size, so the bottom number stays as it is.",
            "%d %s %d = %d".formatted(first, sign, second, result),
            "So it is {%d/%d}.".formatted(result, bottom));
  }

  private static SkillQuestion fractionOf(final Dice dice, final boolean harder) {
    final int bottom = dice.one(3, 4, 5, 8, 10);
    final int top = harder ? dice.from(2, bottom - 1) : 1;
    final int part = dice.from(2, 9);
    final int number = part * bottom;
    final List<String> steps = new ArrayList<>(List.of(
        "Share it into %d: %d ÷ %d = %d".formatted(bottom, number, bottom, part)));
    if (top > 1) {
      steps.add("Take %d of those: %d × %d = %d".formatted(top, part, top, part * top));
    }
    return number("{%d/%d} of %d = ?".formatted(top, bottom, number), part * top)
        .how("Draw a bar cut into %d parts. How much is in each part?".formatted(bottom),
            steps.toArray(String[]::new));
  }

  private static SkillQuestion money(final Dice dice, final boolean harder) {
    if (dice.either()) {
      final int pay = harder ? dice.one(2, 5) : 2;
      final int cost = (pay - 1) * 100 + dice.from(3, 18) * 5;
      final int change = pay * 100 - cost;
      return number("""
          A comic costs £%d and %dp. You pay with a £%d %s. How many pence change do \
          you get?""".formatted(cost / 100, cost % 100, pay, pay == 5 ? "note" : "coin"),
          change).in("p")
          .how("Count up from the price to the next whole pound.",
              "£%d and %dp up to £%d is %dp.".formatted(cost / 100, cost % 100, pay, change));
    }
    final int first = dice.from(9, 19) * 5;
    final int second = dice.from(9, 19) * 5;
    return number("A bun costs %dp and a drink costs %dp. How many pence is that altogether?"
        .formatted(first, second), first + second).in("p")
        .how("Add them in columns.", "%d + %d = %d".formatted(first, second, first + second),
            "%dp is £%d and %dp.".formatted(first + second, (first + second) / 100,
                (first + second) % 100))
        .laidOut(Working.add(0, first, second));
  }

  private static SkillQuestion clock(final Dice dice, final boolean harder) {
    final int hour = dice.from(1, 12);
    if (harder && dice.either()) {
      final int afternoon = dice.from(1, 9);
      final int minute = dice.from(1, 11) * 5;
      final String shown = "%d:%02d".formatted(afternoon, minute);
      return choice("It is %s in the afternoon. What does a 24-hour clock say?".formatted(shown),
          "%d:%02d".formatted(afternoon + 12, minute), dice.among(
              "%d:%02d".formatted(afternoon + 12, minute), 3, List.of(
                  "%02d:%02d".formatted(afternoon, minute),
                  "%d:%02d".formatted(afternoon + 10, minute),
                  "%d:%02d".formatted(afternoon + 13, minute))))
          .how("After 12 noon, keep counting: 1 o’clock is 13.",
              "%d + 12 = %d".formatted(afternoon, afternoon + 12));
    }
    final int minute = dice.from(0, 11) * 5;
    final int previous = (hour + 10) % 12 + 1;
    final int next = hour % 12 + 1;
    final String answer = Written.time(hour, minute);
    return choice("What time is it?", answer, dice.among(answer, 3, List.of(
        Written.time(minute > 30 ? next : previous, minute),
        Written.time(hour, (60 - minute) % 60),
        Written.time(minute == 0 ? 12 : (minute / 5 + 11) % 12 + 1, hour % 12 * 5),
        Written.time(next, 0), Written.time(hour, 30), Written.time(hour, 15))))
        .showing(new Picture(Kind.CLOCK, List.of(hour, minute), List.of(),
            minute == 0
                ? "A clock. The short hand points at %d and the long hand at 12.".formatted(hour)
                : "A clock. The short hand is between %d and %d, and the long hand is at %d."
                    .formatted(hour, next, minute / 5)))
        .how("The short hand shows the hour. The long hand shows the minutes, in 5s.",
            "The long hand is at %s, so it is %s.".formatted(minute == 0 ? 12 : minute / 5,
                minute == 0 ? "o’clock" : minute <= 30 ? "“past”" : "“to” the next hour"),
            "It is %s.".formatted(answer));
  }

  private static SkillQuestion howLong(final Dice dice, final boolean harder) {
    final int minute = dice.from(5, 11) * 5;
    final int start = dice.from(1, 9) * 60 + minute;
    final int toHour = 60 - minute;
    final int after = dice.from(1, harder ? 11 : 6) * 5;
    final int hour = start + toHour;
    return number("%s starts at %s and ends at %s. How many minutes is that?"
        .formatted(dice.one("A cartoon", "A football match", "A swimming lesson", "A party"),
            Written.clock(start), Written.clock(hour + after)), toHour + after).in("minutes")
        .how("Draw a line. Jump to the next o’clock, then on to the end.",
            "%s to %s is %d minutes.".formatted(Written.clock(start), Written.clock(hour), toHour),
            "%s to %s is %d minutes.".formatted(Written.clock(hour), Written.clock(hour + after),
                after),
            "%d + %d = %d".formatted(toHour, after, toHour + after));
  }

  private static SkillQuestion timeFacts(final Dice dice, final boolean harder) {
    final int many = dice.from(2, harder ? 6 : 3);
    return switch (dice.from(0, 4)) {
      case 0 -> number("How many seconds are in %d minutes?".formatted(many), many * 60)
          .how("One minute is 60 seconds.", "%d × 60 = %d".formatted(many, many * 60));
      case 1 -> number("How many minutes are in %d hours?".formatted(many), many * 60)
          .how("One hour is 60 minutes.", "%d × 60 = %d".formatted(many, many * 60));
      case 2 -> number("How many days are in %d weeks?".formatted(many), many * 7)
          .how("One week is 7 days.", "%d × 7 = %d".formatted(many, many * 7));
      default -> {
        final int month = dice.from(0, 12);
        if (month == 12) {
          yield number("How many days are in a leap year?", 366)
              .how("It is one more than an ordinary year.", "365 + 1 = 366");
        }
        yield number("How many days are in %s%s?".formatted(MONTHS.get(month),
            month == 1 ? ", when it is not a leap year" : ""), MONTH_DAYS.get(month))
            .how("Say the rhyme: 30 days have September, April, June and November…",
                "%s has %d days.".formatted(MONTHS.get(month), MONTH_DAYS.get(month)));
      }
    };
  }

  private static SkillQuestion units(final Dice dice, final boolean harder) {
    final List<String> unit = dice.one(List.of("m", "cm", "100"), List.of("cm", "mm", "10"),
        List.of("kg", "g", "1000"), List.of("litres", "ml", "1000"));
    final int size = Integer.parseInt(unit.get(2));
    final int big = dice.from(1, 6);
    final int small = size == 10 ? dice.from(1, 9) : size == 100 ? dice.from(5, 95)
        : dice.from(1, 9) * (harder ? 50 : 100);
    final String name = big == 1 ? unit.get(0).replace("litres", "litre") : unit.get(0);
    return number("%d %s and %d %s is how many %s?".formatted(big, name, small, unit.get(1),
        unit.get(1)), big * size + small).in(unit.get(1))
        .how("1 %s is %s %s.".formatted(unit.get(0).replace("litres", "litre"),
                digits(size), unit.get(1)),
            "%d %s is %s %s.".formatted(big, name, digits((long) big * size), unit.get(1)),
            "%s + %d = %s".formatted(digits((long) big * size), small,
                digits((long) big * size + small)));
  }

  private static SkillQuestion perimeter(final Dice dice, final boolean harder) {
    final int wide = dice.from(harder ? 14 : 5, harder ? 38 : 15);
    final int high = dice.either() ? wide : dice.from(3, wide - 1);
    final boolean square = wide == high;
    final String around = "%d + %d + %d + %d = %d"
        .formatted(wide, high, wide, high, 2 * (wide + high));
    return number("How far is it all the way round this %s?"
        .formatted(square ? "square" : "rectangle"), 2 * (wide + high)).in("cm")
        .showing(new Picture(Kind.RECTANGLE, List.of(wide, high),
            List.of(wide + " cm", square ? "" : high + " cm"),
            square ? "A square with sides of %d cm.".formatted(wide)
                : "A rectangle %d cm wide and %d cm high.".formatted(wide, high)))
        .how("It has four sides. Which ones are the same length?", around);
  }

  private static SkillQuestion angles(final Dice dice, final boolean harder) {
    if (dice.either()) {
      final int turns = dice.from(1, 4);
      return number("How many right angles are in %s?".formatted(List.of("a quarter turn",
          "a half turn", "a three-quarter turn", "a whole turn").get(turns - 1)), turns)
          .how("Stand up and turn. A right angle is a quarter turn.",
              "It is %d quarter %s.".formatted(turns, turns == 1 ? "turn" : "turns"));
    }
    final int size = dice.from(0, 2);
    final int near = harder ? 12 : 30;
    final int degrees = size == 0 ? dice.from(25, 90 - near) : size == 1 ? 90
        : dice.from(90 + near, 160);
    final List<String> all =
        List.of("Smaller than a right angle", "A right angle", "Bigger than a right angle");
    return choice("Is this angle a right angle?", all.get(size), all)
        .showing(new Picture(Kind.ANGLE, List.of(degrees), List.of(), "Two lines that meet, %s."
            .formatted(List.of("with a narrow gap", "like the corner of a book",
                "opened wide").get(size))))
        .how("Hold the corner of a piece of paper against it.",
            "The corner of a page is a right angle.", all.get(size) + ".");
  }

  private static SkillQuestion shapes(final Dice dice, final boolean harder) {
    if (!harder && dice.either()) {
      final String shape = dice.shuffled(SIDES.keySet().stream().sorted().toList()).getFirst();
      return number("How many sides does %s have?".formatted(
          (shape.equals("octagon") ? "an " : "a ") + shape), SIDES.get(shape))
          .how("Draw one and count.", "It has %d sides.".formatted(SIDES.get(shape)));
    }
    final String solid = dice.shuffled(SOLIDS.keySet().stream().sorted().toList()).getFirst();
    final int part = dice.from(0, 2);
    final int answer = SOLIDS.get(solid).get(part);
    return number("How many %s does a %s have?".formatted(
        List.of("faces", "edges", "corners (vertices)").get(part), solid), answer)
        .how(List.of("Faces are the flat sides. Do not forget the bottom.",
                "Edges are where two faces meet. Count top, bottom, then the ones between.",
                "Corners are the points. Count the top, then the bottom.").get(part),
            "A %s has %d faces, %d edges and %d corners.".formatted(solid,
                SOLIDS.get(solid).get(0), SOLIDS.get(solid).get(1), SOLIDS.get(solid).get(2)));
  }

  private static SkillQuestion chart(final Dice dice, final boolean harder) {
    final int gap = harder ? dice.one(4, 10, 20) : dice.one(2, 5);
    final List<String> names = dice.shuffled(dice.one(List.of("Cats", "Dogs", "Fish", "Birds"),
        List.of("Red", "Blue", "Green", "Yellow"), List.of("Apples", "Pears", "Plums", "Grapes")));
    final List<Integer> values = dice.shuffled(List.of(1, 2, 3, 4, 5, 6)).subList(0, 4).stream()
        .map(lines -> lines * gap).toList();
    final List<Integer> drawn = new ArrayList<>(List.of(gap));
    drawn.addAll(values);
    final List<String> described = IntStream.range(0, 4)
        .mapToObj(index -> names.get(index) + " " + values.get(index)).toList();
    final Picture picture = new Picture(Kind.CHART, drawn, names,
        "A bar chart of what children chose. " + String.join(", ", described) + ".");
    final int most = values.get(0) > values.get(1) ? 0 : 1;
    final int big = values.get(most);
    final int small = values.get(1 - most);
    if (dice.either()) {
      return number("How many more children chose %s than %s?".formatted(
          names.get(most).toLowerCase(Locale.UK),
          names.get(1 - most).toLowerCase(Locale.UK)), big - small)
          .showing(picture)
          .how("Check what each line is worth. They go up in %ds.".formatted(gap),
              "%s is %d. %s is %d.".formatted(names.get(most), big, names.get(1 - most), small),
              "%d − %d = %d".formatted(big, small, big - small));
    }
    return number("How many children chose %s or %s altogether?".formatted(
        names.get(0).toLowerCase(Locale.UK),
        names.get(1).toLowerCase(Locale.UK)), big + small)
        .showing(picture)
        .how("Check what each line is worth. They go up in %ds.".formatted(gap),
            "%s is %d. %s is %d.".formatted(names.get(0), values.get(0), names.get(1),
                values.get(1)),
            "%d + %d = %d".formatted(values.get(0), values.get(1), big + small));
  }
}
