package com.simonrowe.coparent.concern;

import java.nio.charset.StandardCharsets;
import java.util.Set;

/**
 * Decides what an evidence file is from its own first bytes, never from its name or the
 * {@code Content-Type} the browser claims. Evidence is screenshots and photos, PDFs, voice notes
 * and short videos, so more kinds are accepted than for documents; HTML, scripts and anything
 * else unrecognised are refused.
 */
public final class ConcernFileType {

  public static final String JPEG = "image/jpeg";
  public static final String PNG = "image/png";
  public static final String WEBP = "image/webp";
  public static final String GIF = "image/gif";
  public static final String HEIC = "image/heic";
  public static final String PDF = "application/pdf";
  public static final String M4A = "audio/mp4";
  public static final String MP3 = "audio/mpeg";
  public static final String WAV = "audio/wav";
  public static final String OGG = "audio/ogg";
  public static final String AMR = "audio/amr";
  public static final String WEBM = "audio/webm";
  public static final String MP4 = "video/mp4";
  public static final String MOV = "video/quicktime";

  private static final Set<String> HEIC_BRANDS = Set.of("heic", "heix", "hevc", "hevx", "mif1",
      "msf1");
  private static final Set<String> AUDIO_BRANDS = Set.of("M4A ", "M4B ", "F4A ");

  private ConcernFileType() {
  }

  /** The content type a file's leading bytes prove it to be, or null for anything else. */
  public static String sniff(final byte[] bytes) {
    if (bytes == null) {
      return null;
    }
    if (startsWith(bytes, 0, 0xFF, 0xD8, 0xFF)) {
      return JPEG;
    }
    if (startsWith(bytes, 0, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)) {
      return PNG;
    }
    if (startsWith(bytes, 0, 'G', 'I', 'F', '8')) {
      return GIF;
    }
    if (startsWith(bytes, 0, 'R', 'I', 'F', 'F') && startsWith(bytes, 8, 'W', 'E', 'B', 'P')) {
      return WEBP;
    }
    if (startsWith(bytes, 0, 'R', 'I', 'F', 'F') && startsWith(bytes, 8, 'W', 'A', 'V', 'E')) {
      return WAV;
    }
    if (startsWith(bytes, 0, '%', 'P', 'D', 'F', '-')) {
      return PDF;
    }
    if (startsWith(bytes, 0, 'O', 'g', 'g', 'S')) {
      return OGG;
    }
    if (startsWith(bytes, 0, '#', '!', 'A', 'M', 'R')) {
      return AMR;
    }
    if (startsWith(bytes, 0, 0x1A, 0x45, 0xDF, 0xA3)) {
      return WEBM;
    }
    if (startsWith(bytes, 0, 'I', 'D', '3')
        || bytes.length >= 2 && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xE0) == 0xE0) {
      return MP3;
    }
    // ISO base media: <4-byte size> "ftyp" <4-byte major brand>
    if (startsWith(bytes, 4, 'f', 't', 'y', 'p') && bytes.length >= 12) {
      final String brand = new String(bytes, 8, 4, StandardCharsets.US_ASCII);
      if (HEIC_BRANDS.contains(brand)) {
        return HEIC;
      }
      if (AUDIO_BRANDS.contains(brand)) {
        return M4A;
      }
      if ("qt  ".equals(brand)) {
        return MOV;
      }
      return MP4;
    }
    return null;
  }

  /** A file extension for a download name. */
  public static String extension(final String mimeType) {
    if (mimeType == null) {
      return "bin";
    }
    return switch (mimeType) {
      case JPEG -> "jpg";
      case PNG -> "png";
      case WEBP -> "webp";
      case GIF -> "gif";
      case HEIC -> "heic";
      case PDF -> "pdf";
      case M4A -> "m4a";
      case MP3 -> "mp3";
      case WAV -> "wav";
      case OGG -> "ogg";
      case AMR -> "amr";
      case WEBM -> "webm";
      case MP4 -> "mp4";
      case MOV -> "mov";
      default -> "bin";
    };
  }

  /** Whether a browser can show the type as an image. HEIC is shown by Safari only. */
  public static boolean isImage(final String mimeType) {
    return mimeType != null && mimeType.startsWith("image/");
  }

  /** Whether the type plays as audio. */
  public static boolean isAudio(final String mimeType) {
    return mimeType != null && mimeType.startsWith("audio/");
  }

  private static boolean startsWith(final byte[] bytes, final int offset, final int... prefix) {
    if (bytes.length < offset + prefix.length) {
      return false;
    }
    for (int index = 0; index < prefix.length; index++) {
      if ((bytes[offset + index] & 0xFF) != prefix[index]) {
        return false;
      }
    }
    return true;
  }
}
