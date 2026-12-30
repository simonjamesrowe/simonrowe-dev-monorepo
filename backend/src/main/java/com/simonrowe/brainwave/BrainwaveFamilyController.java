package com.simonrowe.brainwave;

import com.simonrowe.brainwave.BrainwaveFamilyService.ChildDetails;
import com.simonrowe.brainwave.BrainwaveFamilyService.FamilyView;
import com.simonrowe.brainwave.BrainwaveFamilyService.Progress;
import com.simonrowe.brainwave.BrainwaveFamilyService.WordView;
import com.simonrowe.brainwave.WordSheetReader.ReadWord;
import java.io.IOException;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/** The grown-ups' pages: children, laptops, the weekly scan and the words to listen to. */
@RestController
@RequestMapping("/api/brainwave/family")
public class BrainwaveFamilyController {

  private static final long MAX_PHOTO_BYTES = 10L * 1024 * 1024;

  private final BrainwaveFamilyService families;
  private final WordLibrary words;
  private final WordWriter writer;
  private final WordSheetReader reader;
  private final PlaySessions sessions;
  private final ClipStore clips;

  public BrainwaveFamilyController(final BrainwaveFamilyService families, final WordLibrary words,
      final WordWriter writer, final WordSheetReader reader, final PlaySessions sessions,
      final ClipStore clips) {
    this.families = families;
    this.words = words;
    this.writer = writer;
    this.reader = reader;
    this.sessions = sessions;
    this.clips = clips;
  }

  /** Where the weekly reminder goes. Blank stops it. */
  public record Reminder(String email) {
  }

  /** This week's words, as the grown-up confirmed them. */
  public record WordList(List<String> words) {
  }

  /** What to do about a word that was checked. */
  public enum Verdict {
    FINE, NO_VOICE, LEAVE_OUT
  }

  /** A checked word: a verdict, or a new sentence to record. */
  public record Checked(Verdict verdict, String sentence) {
  }

  /** The laptop to set up. */
  public record NewDevice(String label) {
  }

  /** A laptop's token, shown to the browser once. */
  public record DeviceToken(String token) {
  }

  @GetMapping
  public FamilyView family(@AuthenticationPrincipal final Jwt jwt) {
    return families.view(jwt.getSubject());
  }

  @PutMapping("/reminder")
  public FamilyView reminder(@AuthenticationPrincipal final Jwt jwt,
      @RequestBody final Reminder request) {
    families.setReminderEmail(jwt.getSubject(), request.email());
    return families.view(jwt.getSubject());
  }

  @PostMapping("/children")
  public FamilyView addChild(@AuthenticationPrincipal final Jwt jwt,
      @RequestBody final ChildDetails request) {
    families.addChild(jwt.getSubject(), request);
    return families.view(jwt.getSubject());
  }

  @PutMapping("/children/{id}")
  public FamilyView changeChild(@AuthenticationPrincipal final Jwt jwt,
      @PathVariable final String id, @RequestBody final ChildDetails request) {
    families.changeChild(jwt.getSubject(), id, request);
    return families.view(jwt.getSubject());
  }

  /** Lets a child choose new secret pictures, for when they forget. */
  @DeleteMapping("/children/{id}/pictures")
  public FamilyView forgetPictures(@AuthenticationPrincipal final Jwt jwt,
      @PathVariable final String id) {
    families.forgetPictures(jwt.getSubject(), id);
    return families.view(jwt.getSubject());
  }

  /** Removes a child and everything about them. There is no undo. */
  @DeleteMapping("/children/{id}")
  public FamilyView removeChild(@AuthenticationPrincipal final Jwt jwt,
      @PathVariable final String id) {
    families.removeChild(jwt.getSubject(), id);
    return families.view(jwt.getSubject());
  }

  @GetMapping("/children/{id}/progress")
  public Progress progress(@AuthenticationPrincipal final Jwt jwt,
      @PathVariable final String id) {
    return families.progress(jwt.getSubject(), id);
  }

  /** Reads a photo of the spelling book. Neither the photo nor the words are kept. */
  @PostMapping("/scan")
  public List<ReadWord> scan(@RequestParam final MultipartFile photo) {
    if (photo.isEmpty() || photo.getSize() > MAX_PHOTO_BYTES) {
      throw BrainwaveFamilyService.bad("Use a photo of up to 10 MB");
    }
    try {
      return reader.read(photo.getBytes());
    } catch (IOException exception) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The photo did not arrive whole",
          exception);
    }
  }

  @PostMapping("/children/{id}/words")
  public FamilyView addWords(@AuthenticationPrincipal final Jwt jwt,
      @PathVariable final String id, @RequestBody final WordList request) {
    families.addWords(jwt.getSubject(), id, request.words());
    return families.view(jwt.getSubject());
  }

  @GetMapping("/words")
  public List<WordView> wordsToCheck(@AuthenticationPrincipal final Jwt jwt) {
    return words.toCheck(families.family(jwt.getSubject()).id()).stream().map(WordView::of)
        .toList();
  }

  @PutMapping("/words/{id}")
  public List<WordView> check(@AuthenticationPrincipal final Jwt jwt,
      @PathVariable final String id, @RequestBody final Checked request) {
    final Word word = words.find(id).orElseThrow(() ->
        new ResponseStatusException(HttpStatus.NOT_FOUND, "No such word"));
    if (request.sentence() != null) {
      final String sentence = request.sentence().strip();
      if (!writer.usable(word.text(), sentence)) {
        throw BrainwaveFamilyService.bad("""
            Write one plain sentence with "%s" in it exactly once, starting with a capital and \
            ending with a full stop.""".formatted(word.text()));
      }
      words.setSentence(id, sentence);
    } else if (request.verdict() == Verdict.FINE) {
      words.setProblem(id, null);
    } else if (request.verdict() == Verdict.NO_VOICE && word.source() != Word.Source.EXTRA) {
      words.setProblem(id, Word.NO_VOICE);
    } else if (request.verdict() == Verdict.LEAVE_OUT && word.source() == Word.Source.EXTRA) {
      words.leaveOut(id);
    } else {
      throw BrainwaveFamilyService.bad("That cannot be done to this word");
    }
    return wordsToCheck(jwt);
  }

  @GetMapping("/clips/{file}")
  public ResponseEntity<byte[]> clip(@PathVariable final String file) {
    return PlayController.clipResponse(clips, file);
  }

  @PostMapping("/devices")
  public DeviceToken addDevice(@AuthenticationPrincipal final Jwt jwt,
      @RequestBody final NewDevice request) {
    return new DeviceToken(sessions.addDevice(families.family(jwt.getSubject()).id(),
        BrainwaveFamilyService.label(request.label())));
  }

  @DeleteMapping("/devices/{id}")
  public FamilyView removeDevice(@AuthenticationPrincipal final Jwt jwt,
      @PathVariable final String id) {
    sessions.removeDevice(families.family(jwt.getSubject()).id(), id);
    return families.view(jwt.getSubject());
  }
}
