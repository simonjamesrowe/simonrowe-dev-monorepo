package com.simonrowe.brainwave;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Pins the voice recordings to their own volume in production. Without it every deploy would
 * delete them, and making them again costs weeks of the month's voice allowance.
 */
class BrainwaveMediaPersistenceTest {

  private static final Path COMPOSE = Path.of("..", "docker-compose.prod.yml");
  private static final String MOUNT_POINT = "/workspace/brainwave-media";

  @Test
  void recordingsAreOnTheirOwnNamedVolume() throws IOException {
    List<String> backend = serviceBlock("backend");

    assertThat(backend).anySatisfy(line -> assertThat(line.trim())
        .isEqualTo("- brainwave-media:" + MOUNT_POINT));
    assertThat(backend).anySatisfy(line -> assertThat(line.trim())
        .isEqualTo("BRAINWAVE_MEDIA_PATH: " + MOUNT_POINT + "/"));
    assertThat(Files.readString(COMPOSE)).containsPattern("(?m)^  brainwave-media:\\s*$");
  }

  @Test
  void recordingsAreNotUnderTheUnauthenticatedUploadsPath() {
    assertThat(MOUNT_POINT).doesNotStartWith("/workspace/uploads");
  }

  private List<String> serviceBlock(final String service) throws IOException {
    List<String> lines = Files.readAllLines(COMPOSE);
    int start = lines.indexOf("  " + service + ":");
    assertThat(start).as("no `%s` service in the compose file", service).isNotNegative();
    int end = start + 1;
    while (end < lines.size() && !lines.get(end).matches("^ {2}\\S.*")) {
      end++;
    }
    return lines.subList(start, end);
  }
}
