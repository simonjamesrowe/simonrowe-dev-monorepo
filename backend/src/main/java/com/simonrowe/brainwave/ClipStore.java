package com.simonrowe.brainwave;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Keeps recordings on disk, each named by the SHA-256 of the voice and the text it speaks, so the
 * same text is never paid for twice. Not under {@code uploads/}, which is served to anyone.
 */
@Component
public class ClipStore {

  private static final Pattern NAME = Pattern.compile("[0-9a-f]{64}\\.mp3");

  private final Path root;

  public ClipStore(final BrainwaveProperties properties) {
    this.root = Path.of(properties.mediaPath()).toAbsolutePath().normalize();
  }

  static String nameFor(final String voice, final String text) {
    return sha256(voice + "\n" + text) + ".mp3";
  }

  static String sha256(final String text) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
          .digest(text.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException impossible) {
      throw new IllegalStateException(impossible);
    }
  }

  void store(final String name, final byte[] bytes) {
    try {
      Files.createDirectories(root);
      // Written aside and moved, so a crash part way never leaves half a recording to be reused.
      final Path part = Files.createTempFile(root, "clip", ".part");
      Files.write(part, bytes);
      Files.move(part, root.resolve(checked(name)),
          java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    } catch (IOException exception) {
      throw new UncheckedIOException("Could not store recording " + name, exception);
    }
  }

  /** The recording's bytes, or empty when the name is not one of ours or the file is missing. */
  public Optional<byte[]> read(final String name) {
    if (!NAME.matcher(name).matches() || !Files.isRegularFile(root.resolve(name))) {
      return Optional.empty();
    }
    try {
      return Optional.of(Files.readAllBytes(root.resolve(name)));
    } catch (IOException exception) {
      throw new UncheckedIOException("Could not read recording " + name, exception);
    }
  }

  private static String checked(final String name) {
    if (!NAME.matcher(name).matches()) {
      throw new IllegalArgumentException("Not a recording's name");
    }
    return name;
  }
}
