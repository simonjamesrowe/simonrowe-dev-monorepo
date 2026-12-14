package com.simonrowe.coparent.concern;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/** Evidence types are decided by bytes, and anything a browser might run is refused. */
class ConcernFileTypeTest {

  @Test
  void recognisesPhotosDocumentsVoiceNotesAndVideo() {
    assertThat(ConcernFileType.sniff(bytes(0xFF, 0xD8, 0xFF, 0xE0))).isEqualTo("image/jpeg");
    assertThat(ConcernFileType.sniff(bytes(0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)))
        .isEqualTo("image/png");
    assertThat(ConcernFileType.sniff(ascii("%PDF-1.7"))).isEqualTo("application/pdf");
    assertThat(ConcernFileType.sniff(ascii("ID3\u0004\0\0"))).isEqualTo("audio/mpeg");
    assertThat(ConcernFileType.sniff(ascii("RIFF\0\0\0\0WAVEfmt "))).isEqualTo("audio/wav");
    assertThat(ConcernFileType.sniff(ascii("RIFF\0\0\0\0WEBPVP8 "))).isEqualTo("image/webp");
    assertThat(ConcernFileType.sniff(ascii("OggS\0"))).isEqualTo("audio/ogg");
    assertThat(ConcernFileType.sniff(ascii("#!AMR\n"))).isEqualTo("audio/amr");
    assertThat(ConcernFileType.sniff(bytes(0x1A, 0x45, 0xDF, 0xA3))).isEqualTo("audio/webm");
    assertThat(ConcernFileType.sniff(ftyp("M4A "))).isEqualTo("audio/mp4");
    assertThat(ConcernFileType.sniff(ftyp("heic"))).isEqualTo("image/heic");
    assertThat(ConcernFileType.sniff(ftyp("qt  "))).isEqualTo("video/quicktime");
    assertThat(ConcernFileType.sniff(ftyp("isom"))).isEqualTo("video/mp4");
  }

  @Test
  void refusesMarkupScriptsAndEmptyFiles() {
    assertThat(ConcernFileType.sniff(ascii("<html><script>"))).isNull();
    assertThat(ConcernFileType.sniff(ascii("<svg onload=alert(1)>"))).isNull();
    assertThat(ConcernFileType.sniff(ascii("PK\u0003\u0004"))).isNull();
    assertThat(ConcernFileType.sniff(new byte[0])).isNull();
    assertThat(ConcernFileType.sniff(null)).isNull();
    assertThat(ConcernFileType.sniff(ascii("abcdftyp"))).isNull();
  }

  @Test
  void displayNameNeverCarriesPath() {
    assertThat(ConcernUploads.fileName("../../etc/passwd", "image/jpeg")).isEqualTo("passwd");
    assertThat(ConcernUploads.fileName("C:\\Users\\me\\Call log.jpg", "image/jpeg"))
        .isEqualTo("Call log.jpg");
    assertThat(ConcernUploads.fileName("..", "audio/mpeg")).isEqualTo("evidence.mp3");
    assertThat(ConcernUploads.fileName(null, "application/pdf")).isEqualTo("evidence.pdf");
    assertThat(ConcernUploads.fileName("a\"b<c>.png", "image/png")).isEqualTo("abc.png");
  }

  @Test
  void anUploadNeverPrintsItsBytes() {
    final ConcernUploads.Upload upload = new ConcernUploads.Upload("a.jpg", "image/jpeg",
        bytes(0xFF, 0xD8, 0xFF));
    assertThat(upload.toString()).contains("<3 bytes>").doesNotContain("-1, -40");
    assertThat(upload).isEqualTo(new ConcernUploads.Upload("a.jpg", "image/jpeg",
        bytes(0xFF, 0xD8, 0xFF)));
  }

  private static byte[] ftyp(final String brand) {
    return ascii("\0\0\0\u0018ftyp" + brand + "\0\0\0\0");
  }

  private static byte[] ascii(final String value) {
    return value.getBytes(StandardCharsets.ISO_8859_1);
  }

  private static byte[] bytes(final int... values) {
    final byte[] out = new byte[values.length];
    for (int i = 0; i < values.length; i++) {
      out[i] = (byte) values[i];
    }
    return out;
  }
}
