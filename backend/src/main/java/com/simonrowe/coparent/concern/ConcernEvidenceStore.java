package com.simonrowe.coparent.concern;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import org.bson.types.ObjectId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Keeps evidence files for the concerns log on disk, one file each.
 *
 * <p><b>Deliberately not under {@code uploads/}</b>, which is served with no authorisation at
 * all. These are reachable only through {@code ConcernController}, and only by the parent who
 * wrote the concern, and they live on their own volume in production.
 *
 * <p>Files are named {@code <familyId>/<fileId>}, both ObjectId hex; nothing a parent chose,
 * such as the original filename, becomes part of a path. The app never deletes a stored file.
 */
@Component
public class ConcernEvidenceStore {

  private static final Logger LOG = LoggerFactory.getLogger(ConcernEvidenceStore.class);

  private final Path root;

  public ConcernEvidenceStore(
      // Relative to the backend's working directory locally; absolute and on a named volume in
      // production, or every deploy would delete the files from the container's writable layer.
      @Value("${coparent.concern-path:coparent-concerns/}") final String path) {
    this.root = Path.of(path).toAbsolutePath().normalize();
  }

  /** Writes a file's bytes. Failures are thrown: an upload must not report success. */
  public void store(final ObjectId familyId, final ObjectId fileId, final byte[] bytes) {
    final Path file = pathFor(familyId, fileId);
    try {
      Files.createDirectories(file.getParent());
      Files.write(file, bytes);
    } catch (IOException exception) {
      throw new UncheckedIOException("Could not store evidence file " + fileId, exception);
    }
  }

  /** Reads a file's bytes, or empty when the file is missing. */
  public Optional<byte[]> read(final ObjectId familyId, final ObjectId fileId) {
    final Path file = pathFor(familyId, fileId);
    if (!Files.isRegularFile(file)) {
      return Optional.empty();
    }
    try {
      return Optional.of(Files.readAllBytes(file));
    } catch (IOException exception) {
      LOG.warn("Could not read evidence file {}: {}", fileId, exception.getMessage());
      return Optional.empty();
    }
  }

  /**
   * Removes a file written moments ago whose concern was then not updated. The only deletion
   * this store performs: a file no concern lists is unreachable, so this is tidying, never loss.
   */
  void discard(final ObjectId familyId, final ObjectId fileId) {
    try {
      Files.deleteIfExists(pathFor(familyId, fileId));
    } catch (IOException exception) {
      LOG.warn("Could not discard evidence file {}: {}", fileId, exception.getMessage());
    }
  }

  /** The directory backups read from and restores write to. */
  public Path root() {
    return root;
  }

  private Path pathFor(final ObjectId familyId, final ObjectId fileId) {
    final Path resolved = root.resolve(familyId.toHexString()).resolve(fileId.toHexString())
        .normalize();
    if (!resolved.startsWith(root)) {
      throw new IllegalArgumentException("Evidence path escapes the store");
    }
    return resolved;
  }
}
