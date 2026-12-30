package com.simonrowe.brainwave;

import java.util.ArrayList;
import java.util.List;

/**
 * Finds the spoken parts of a recording by reading how loud each MP3 frame says it is.
 *
 * <p>A word is recorded as "word. sentence. word." with a pause between. "Just the word" plays
 * the last part, because the voice starts or stops too sharply when asked for one word alone, so
 * the app has to know where that part starts. Every Layer III frame carries a {@code global_gain}
 * field: the loudness of its loudest sample step. Reading it needs no audio decoder.
 *
 * <p>Checked on fourteen real recordings: at {@link #LOUD} each splits into exactly three parts,
 * within 0.06 s of where ffmpeg hears them start. A comma in the sentence can add a part.
 *
 * <p>Only the shape Google returns is accepted: MPEG-2 Layer III, 24 kHz, mono, one granule of
 * 24 ms a frame. Anything else is an empty list, and the recording is not used.
 */
final class SpeechParts {

  static final int FRAME_MS = 24;
  /** Breath and room tone sit at 110 to 135, speech at 142 and over. */
  private static final int LOUD = 140;
  /** Shorter silences belong to the word: the stop before the "p" sound in "unhappy". */
  private static final int JOIN_FRAMES = 9;
  private static final int SHORTEST_PART_FRAMES = 4;
  private static final int[] KBPS = {0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160};
  private static final int SAMPLE_RATE = 24_000;
  private static final int SIDE_INFO_BYTES = 9;

  /** One stretch of speech. */
  record Part(int startMs, int endMs) {
  }

  private SpeechParts() {
  }

  /** The spoken parts in order, or an empty list when the stream is not one this can read. */
  static List<Part> of(final byte[] mp3) {
    final List<int[]> runs = new ArrayList<>();
    int offset = 0;
    int frame = 0;
    while (offset < mp3.length) {
      final int length = frameLength(mp3, offset);
      if (length == 0) {
        return List.of();
      }
      if (loud(mp3, offset)) {
        final int[] last = runs.isEmpty() ? null : runs.getLast();
        if (last != null && frame - last[1] <= JOIN_FRAMES) {
          last[1] = frame + 1;
        } else {
          runs.add(new int[] {frame, frame + 1});
        }
      }
      offset += length;
      frame++;
    }
    return runs.stream().filter(run -> run[1] - run[0] >= SHORTEST_PART_FRAMES)
        .map(run -> new Part(run[0] * FRAME_MS, run[1] * FRAME_MS)).toList();
  }

  /** The whole recording's length. */
  static int durationMs(final byte[] mp3) {
    int offset = 0;
    int frames = 0;
    while (offset < mp3.length) {
      final int length = frameLength(mp3, offset);
      if (length == 0) {
        return 0;
      }
      offset += length;
      frames++;
    }
    return frames * FRAME_MS;
  }

  /** The frame's length in bytes, or 0 when what is here is not a frame this can read. */
  private static int frameLength(final byte[] mp3, final int offset) {
    if (offset + 6 + SIDE_INFO_BYTES > mp3.length) {
      return 0;
    }
    final int b1 = mp3[offset + 1] & 0xff;
    final int b2 = mp3[offset + 2] & 0xff;
    final int channelMode = (mp3[offset + 3] & 0xff) >> 6;
    final boolean mpeg2LayerIii = (mp3[offset] & 0xff) == 0xff && (b1 & 0xfe) == 0xf2;
    final int bitrate = b2 >> 4;
    final int rate = b2 >> 2 & 0x3;
    if (!mpeg2LayerIii || bitrate == 0 || bitrate == 15 || rate != 1 || channelMode != 3) {
      return 0;
    }
    final int length = 72 * KBPS[bitrate] * 1000 / SAMPLE_RATE + (b2 >> 1 & 0x1);
    return offset + length > mp3.length ? 0 : length; // A last frame cut short is a bad download.
  }

  private static boolean loud(final byte[] mp3, final int offset) {
    final boolean hasCrc = (mp3[offset + 1] & 0x1) == 0;
    final int side = offset + 4 + (hasCrc ? 2 : 0);
    // main_data_begin 8 bits, private 1, part2_3_length 12, big_values 9, global_gain 8.
    final int bigValues = bits(mp3, side, 21, 9);
    // A frame of pure digital silence stores a meaningless 210 as its gain and no values.
    return bigValues > 0 && bits(mp3, side, 30, 8) >= LOUD;
  }

  private static int bits(final byte[] bytes, final int base, final int from, final int count) {
    int value = 0;
    for (int bit = from; bit < from + count; bit++) {
      value = value << 1 | (bytes[base + bit / 8] >> 7 - bit % 8 & 0x1);
    }
    return value;
  }
}
