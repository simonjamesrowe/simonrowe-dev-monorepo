package com.simonrowe.coparent.concern;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/**
 * Checks the evidence files of one upload before anything is written: 1 to 10 files, each a
 * type {@link ConcernFileType} recognises from its bytes, at most 20 MB each and 60 MB
 * together, the same request limits as documents so the nginx and Spring limits already set
 * for those fit here too.
 */
public final class ConcernUploads {

  public static final int MAX_FILES = 10;
  public static final long MAX_FILE_BYTES = 20L * 1024 * 1024;
  public static final long MAX_REQUEST_BYTES = 60L * 1024 * 1024;
  public static final int MAX_FILE_NAME = 100;

  private ConcernUploads() {
  }

  /**
   * One checked file. Equality reads the bytes and {@code toString} gives only their length, so
   * a photo of a child never reaches a log line.
   *
   * @param fileName the name it was uploaded with, reduced to plain characters, for display
   * @param mimeType the type its bytes proved it to be
   * @param bytes the file
   */
  public record Upload(String fileName, String mimeType, byte[] bytes) {

    @Override
    public boolean equals(final Object other) {
      return other instanceof Upload that
          && Objects.equals(fileName, that.fileName)
          && Objects.equals(mimeType, that.mimeType)
          && Arrays.equals(bytes, that.bytes);
    }

    @Override
    public int hashCode() {
      return Objects.hash(fileName, mimeType) * 31 + Arrays.hashCode(bytes);
    }

    @Override
    public String toString() {
      return "Upload[fileName=%s, mimeType=%s, bytes=<%d bytes>]"
          .formatted(fileName, mimeType, bytes == null ? 0 : bytes.length);
    }
  }

  /** Reads and checks multipart files. */
  public static List<Upload> fromMultipart(final List<MultipartFile> files) {
    final List<Upload> raw = new ArrayList<>();
    if (files != null) {
      for (final MultipartFile file : files) {
        if (file == null) {
          continue;
        }
        if (file.getSize() > MAX_FILE_BYTES) {
          throw badRequest("Each file can be up to 20 MB");
        }
        try {
          raw.add(new Upload(file.getOriginalFilename(), null, file.getBytes()));
        } catch (IOException exception) {
          throw badRequest("A file could not be read");
        }
      }
    }
    return check(raw);
  }

  /**
   * Checks files, whoever supplies them. The type is always worked out again from the bytes,
   * so a caller cannot bring its own idea of it.
   */
  public static List<Upload> check(final List<Upload> uploads) {
    if (uploads == null || uploads.isEmpty()) {
      throw badRequest("Add at least one file");
    }
    if (uploads.size() > MAX_FILES) {
      throw badRequest("Add up to " + MAX_FILES + " files at a time");
    }
    long total = 0;
    final List<Upload> checked = new ArrayList<>(uploads.size());
    for (final Upload upload : uploads) {
      final byte[] bytes = upload == null ? null : upload.bytes();
      if (bytes == null || bytes.length == 0) {
        throw badRequest("A file is empty");
      }
      if (bytes.length > MAX_FILE_BYTES) {
        throw badRequest("Each file can be up to 20 MB");
      }
      total += bytes.length;
      final String type = ConcernFileType.sniff(bytes);
      if (type == null) {
        throw badRequest(
            "Files must be photos or screenshots, PDFs, voice notes or short videos");
      }
      checked.add(new Upload(fileName(upload.fileName(), type), type, bytes));
    }
    if (total > MAX_REQUEST_BYTES) {
      throw badRequest("The files together can be up to 60 MB. Add the rest separately.");
    }
    return List.copyOf(checked);
  }

  /**
   * A display name kept to plain characters. Never used as a path, and only ever sent back
   * through {@code ContentDisposition}, which encodes it besides.
   */
  static String fileName(final String original, final String mimeType) {
    String name = original == null ? ""
        : original.replace('\\', '/');
    name = name.substring(name.lastIndexOf('/') + 1)
        .replaceAll("[^A-Za-z0-9 ._()-]", "").strip();
    if (name.length() > MAX_FILE_NAME) {
      name = name.substring(name.length() - MAX_FILE_NAME).strip();
    }
    if (name.isEmpty() || name.chars().allMatch(c -> c == '.')) {
      name = "evidence." + ConcernFileType.extension(mimeType);
    }
    return name;
  }

  private static ResponseStatusException badRequest(final String message) {
    return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
  }
}
