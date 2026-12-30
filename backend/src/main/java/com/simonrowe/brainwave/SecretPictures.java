package com.simonrowe.brainwave;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Three secret pictures, picked in order from nine. They keep a brother or sister from playing as
 * someone else; they are not a password. Only a laptop a grown-up set up can try them at all.
 */
@Component
public class SecretPictures {

  static final Set<String> CHOICES = Set.of("bike", "pizza", "moon", "ball", "octopus",
      "guitar", "strawberry", "rocket", "socks");
  static final int LENGTH = 3;
  static final int TRIES = 5;
  static final Duration PAUSE = Duration.ofMinutes(5);

  private final PasswordEncoder encoder = new BCryptPasswordEncoder();
  private final Map<String, Tries> tries = new ConcurrentHashMap<>();
  private final Clock clock;

  public SecretPictures(final Clock clock) {
    this.clock = clock;
  }

  private record Tries(int wrong, Instant last) {
  }

  String hash(final List<String> pictures) {
    if (pictures == null || pictures.size() != LENGTH
        || !pictures.stream().allMatch(name -> name != null && CHOICES.contains(name))) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Pick three pictures");
    }
    return encoder.encode(String.join(",", pictures));
  }

  /** Forgets wrong tries on this laptop, once the child has chosen new pictures there. */
  void startAgain(final Player device, final Child child) {
    tries.remove(device.deviceId() + ":" + child.id());
  }

  /** Throws unless these are the child's pictures. Five wrong tries in a row means a wait. */
  void check(final Player device, final Child child, final List<String> pictures) {
    final String key = device.deviceId() + ":" + child.id();
    final Instant now = clock.instant();
    // Counted before checking, in one step, so guesses sent together cannot slip past the limit.
    final Tries counted = tries.compute(key, (same, held) ->
        held == null || !held.last().plus(PAUSE).isAfter(now) ? new Tries(1, now)
            : new Tries(held.wrong() + 1, held.wrong() >= TRIES ? held.last() : now));
    if (counted.wrong() > TRIES) {
      throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
          "Too many tries. Ask a grown-up, or wait five minutes.");
    }
    if (pictures == null || pictures.size() != LENGTH
        || !encoder.matches(String.join(",", pictures), child.pictureHash())) {
      throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not those pictures. Try again.");
    }
    tries.remove(key);
  }
}
