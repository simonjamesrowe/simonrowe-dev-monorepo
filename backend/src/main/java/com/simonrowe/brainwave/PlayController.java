package com.simonrowe.brainwave;

import com.simonrowe.brainwave.PlayService.Album;
import com.simonrowe.brainwave.PlayService.Answered;
import com.simonrowe.brainwave.PlayService.Home;
import com.simonrowe.brainwave.PlayService.RoundView;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** What a child's laptop can call. Every route takes its child from the session, never the URL. */
@RestController
@RequestMapping("/api/brainwave/play")
public class PlayController {

  private final PlayService play;
  private final PlaySessions sessions;
  private final SecretPictures pictures;
  private final ClipStore clips;
  private final Trials trials;

  public PlayController(final PlayService play, final PlaySessions sessions,
      final SecretPictures pictures, final ClipStore clips,
      final Trials trials) {
    this.play = play;
    this.sessions = sessions;
    this.pictures = pictures;
    this.clips = clips;
    this.trials = trials;
  }

  /**
   * A child to choose on the sign-in screen.
   *
   * @param choosing whether they still have to choose their secret pictures
   */
  public record Who(String childId, String nickname, String mascot, int year, boolean choosing) {
  }

  /** A child's choice of themselves and their three secret pictures, in order. */
  public record SignIn(String childId, List<String> pictures) {
  }

  /** The token to play with. */
  public record SignedIn(String token) {
  }

  /** A round to start: of one spelling pattern, when one is named. */
  public record NewRound(Round.Kind kind, RoundPlanner.Focus focus, String pattern) {
  }

  /** What was typed for one word. */
  public record Answer(String roundId, int position, int go, String typed) {
  }

  /** The word whose recording sounded wrong. */
  public record WrongSound(String roundId, int position) {
  }

  @GetMapping("/who")
  public List<Who> who(@AuthenticationPrincipal final Player device) {
    return play.family(device.familyId()).stream().map(child ->
        new Who(child.id(), child.nickname(), child.mascot(), child.year(),
            child.choosing())).toList();
  }

  @PostMapping("/sign-in")
  public SignedIn signIn(@AuthenticationPrincipal final Player device,
      @RequestBody final SignIn request) {
    final Child child = childOn(device, request);
    if (child.choosing()) {
      throw new ResponseStatusException(HttpStatus.CONFLICT,
          "It’s time to choose new secret pictures.");
    }
    pictures.check(device, child, request.pictures());
    return new SignedIn(sessions.addChild(device, child.id()));
  }

  /** A child's own choice of secret pictures, the first time they play. It signs them in too. */
  @PostMapping("/pictures")
  public SignedIn choosePictures(@AuthenticationPrincipal final Player device,
      @RequestBody final SignIn request) {
    final Child child = childOn(device, request);
    if (!play.choosePictures(child.id(), pictures.hash(request.pictures()))) {
      throw new ResponseStatusException(HttpStatus.CONFLICT,
          "You already have secret pictures. Tap those.");
    }
    pictures.startAgain(device, child);
    return new SignedIn(sessions.addChild(device, child.id()));
  }

  private Child childOn(final Player device, final SignIn request) {
    return play.family(device.familyId()).stream()
        .filter(found -> found.id().equals(request.childId())).findFirst()
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Who is that?"));
  }

  @PostMapping("/sign-out")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void signOut(@AuthenticationPrincipal final Player player) {
    sessions.signOut(player);
    trials.finish(player);
  }

  @GetMapping("/home")
  public Home home(@AuthenticationPrincipal final Player player) {
    return play.home(player);
  }

  @GetMapping("/album")
  public Album album(@AuthenticationPrincipal final Player player) {
    return play.album(player);
  }

  @PostMapping("/rounds")
  public RoundView start(@AuthenticationPrincipal final Player player,
      @RequestBody final NewRound request) {
    return play.start(player, request.kind() == null ? Round.Kind.PRACTICE : request.kind(),
        request.focus() == null ? RoundPlanner.Focus.NEXT : request.focus(), request.pattern());
  }

  /** The round being played, or 204 when there is none. */
  @GetMapping("/rounds/current")
  public ResponseEntity<RoundView> current(@AuthenticationPrincipal final Player player) {
    final RoundView view = play.current(player);
    return view == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(view);
  }

  @PostMapping("/answers")
  public Answered answer(@AuthenticationPrincipal final Player player,
      @RequestBody final Answer request) {
    return play.answer(player, request.roundId(), request.position(), request.go(),
        request.typed());
  }

  @PostMapping("/wrong-sound")
  public RoundView wrongSound(@AuthenticationPrincipal final Player player,
      @RequestBody final WrongSound request) {
    return play.soundedWrong(player, request.roundId(), request.position());
  }

  @GetMapping("/clips/{file}")
  public ResponseEntity<byte[]> clip(@PathVariable final String file) {
    return clipResponse(clips, file);
  }

  static ResponseEntity<byte[]> clipResponse(final ClipStore clips, final String file) {
    return clips.read(file).map(bytes -> ResponseEntity.ok()
        .contentType(MediaType.parseMediaType("audio/mpeg"))
        .header("X-Content-Type-Options", "nosniff").body(bytes))
        .orElseGet(() -> ResponseEntity.notFound().build());
  }
}
