package com.simonrowe.brainwave.skills;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * An exact number, held as a fraction in its lowest terms, so 0.5, 1/2 and 4/8 are all equal and
 * nothing is ever rounded.
 */
public record Amount(BigInteger top, BigInteger bottom) {

  /** Longer than any answer. Also what keeps a silly one from being slow to work out. */
  static final int MAX_TYPED = 24;
  private static final Pattern DECIMAL = Pattern.compile("-?+(?:\\d++(?:\\.\\d*+)?+|\\.\\d++)");
  private static final Pattern FRACTION =
      Pattern.compile("(-?+)(?:(\\d++)\\s++)?(\\d++)\\s*+/\\s*+(\\d++)");
  /** What children write around a number: a pound sign in front, or units after it. */
  private static final Pattern AROUND =
      Pattern.compile("^£\\s*+|\\s*+(?:%|°C?+|[a-z]++[²³23]?+)$", Pattern.CASE_INSENSITIVE);

  public Amount {
    if (bottom.signum() == 0) {
      throw new ArithmeticException("A fraction cannot have 0 underneath");
    }
    final BigInteger shared = top.gcd(bottom).multiply(BigInteger.valueOf(bottom.signum()));
    top = top.divide(shared);
    bottom = bottom.divide(shared);
  }

  public static Amount of(final long whole) {
    return of(whole, 1);
  }

  public static Amount of(final long top, final long bottom) {
    return new Amount(BigInteger.valueOf(top), BigInteger.valueOf(bottom));
  }

  /** Reads what somebody typed: 1,234 or 3.5 or -7 or 3/4 or 1 3/4 or £2.50 or 24 cm. */
  public static Optional<Amount> read(final String typed) {
    if (typed == null || typed.length() > MAX_TYPED) {
      return Optional.empty();
    }
    final String plain = AROUND.matcher(typed.strip().replace('−', '-').replace('–', '-')
        .replace(",", "")).replaceAll("").strip();
    final Matcher fraction = FRACTION.matcher(plain);
    if (fraction.matches()) {
      return fraction(fraction);
    }
    final String number = plain.replace(" ", "");
    return DECIMAL.matcher(number).matches() ? Optional.of(decimal(number)) : Optional.empty();
  }

  private static Optional<Amount> fraction(final Matcher found) {
    final BigInteger bottom = new BigInteger(found.group(4));
    if (bottom.signum() == 0) {
      return Optional.empty();
    }
    final BigInteger whole =
        found.group(2) == null ? BigInteger.ZERO : new BigInteger(found.group(2));
    final BigInteger top = whole.multiply(bottom).add(new BigInteger(found.group(3)));
    return Optional.of(new Amount(found.group(1).isEmpty() ? top : top.negate(), bottom));
  }

  private static Amount decimal(final String number) {
    final BigDecimal value = new BigDecimal(number);
    return new Amount(value.movePointRight(value.scale()).toBigIntegerExact(),
        BigInteger.TEN.pow(value.scale()));
  }

  public Amount plus(final Amount other) {
    return new Amount(top.multiply(other.bottom).add(other.top.multiply(bottom)),
        bottom.multiply(other.bottom));
  }

  public Amount minus(final Amount other) {
    return plus(new Amount(other.top.negate(), other.bottom));
  }

  public Amount times(final Amount other) {
    return new Amount(top.multiply(other.top), bottom.multiply(other.bottom));
  }

  public Amount over(final Amount other) {
    return new Amount(top.multiply(other.bottom), bottom.multiply(other.top));
  }

  boolean whole() {
    return bottom.equals(BigInteger.ONE);
  }

  /** As a whole number or a decimal. Only for amounts that end, such as 3/4 and not 1/3. */
  String asDecimal() {
    final BigDecimal value =
        new BigDecimal(top).divide(new BigDecimal(bottom)).stripTrailingZeros();
    final String format = "%%,.%df".formatted(Math.max(0, value.scale()));
    return properMinus(String.format(Locale.UK, format, value));
  }

  /** As it would be written by hand: 3/4, or 1 3/4 when it is more than one. */
  String asFraction() {
    if (whole()) {
      return properMinus(top.toString());
    }
    final BigInteger[] parts = top.abs().divideAndRemainder(bottom);
    final String whole = parts[0].signum() == 0 ? "" : parts[0] + " ";
    return "%s%s{%s/%s}".formatted(top.signum() < 0 ? "−" : "", whole, parts[1], bottom);
  }

  /** Puts a proper minus sign in, which a hyphen is not. */
  static String properMinus(final String number) {
    return number.replace('-', '−');
  }
}
