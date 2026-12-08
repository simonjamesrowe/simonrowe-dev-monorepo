package com.simonrowe.clienterror;

/**
 * Makes untrusted text from a browser safe for one log line: cut to a fixed length first, then
 * every control character (line breaks included) becomes a single space, so a report can neither
 * forge a second log line nor grow past its budget. A plain loop rather than a regex, because the
 * input is unbounded and attacker-controlled.
 */
final class ClientErrorText {

  private ClientErrorText() {
  }

  /** The text cut to {@code max} characters with control characters flattened, or "-". */
  static String clean(final String text, final int max) {
    if (text == null || text.isBlank()) {
      return "-";
    }
    final String cut = text.length() > max ? text.substring(0, max) : text;
    final StringBuilder out = new StringBuilder(cut.length() + 1);
    boolean lastWasSpace = false;
    for (int i = 0; i < cut.length(); i++) {
      final char c = cut.charAt(i);
      final boolean space = Character.isISOControl(c) || Character.isWhitespace(c);
      if (space) {
        if (!lastWasSpace) {
          out.append(' ');
        }
      } else {
        out.append(c);
      }
      lastWasSpace = space;
    }
    final String result = out.toString().strip();
    if (result.isEmpty()) {
      return "-";
    }
    return text.length() > max ? result + "…" : result;
  }

  /**
   * A page path with its query and fragment removed, since those can carry invitation tokens.
   * Anything that is not a path is reported as "-".
   */
  static String path(final String path) {
    if (path == null || !path.startsWith("/")) {
      return "-";
    }
    int end = path.length();
    final int query = path.indexOf('?');
    if (query >= 0) {
      end = query;
    }
    final int fragment = path.indexOf('#');
    if (fragment >= 0 && fragment < end) {
      end = fragment;
    }
    return clean(path.substring(0, end), 200);
  }
}
