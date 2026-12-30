package com.simonrowe.dataops;

import static org.assertj.core.api.Assertions.assertThat;

import com.simonrowe.AbstractIntegrationTest;
import com.simonrowe.brainwave.BrainwaveArchive;
import com.simonrowe.brainwave.BrainwaveTestData;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.ZipFile;
import org.bson.Document;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.IndexInfo;

/** A child's album is weeks of work and exists nowhere else, so it must survive a restore. */
class BrainwaveBackupTest extends AbstractIntegrationTest {

  private static final String CLIP = "a".repeat(64) + ".mp3";

  @Autowired
  private BrainwaveArchive archive;

  @Autowired
  private BackupService backups;

  @Autowired
  private RestoreService restores;

  private MongoTemplate mongo;
  private Path zip;

  @BeforeEach
  void startEmpty() {
    mongo = archive.mongo();
    BrainwaveTestData.empty(mongo);
  }

  @AfterEach
  void removeTheArchive() throws Exception {
    if (zip != null) {
      Files.deleteIfExists(zip);
    }
    Files.deleteIfExists(Path.of(archive.mediaPath(), CLIP));
  }

  /**
   * Finds the collections itself, so one added later and forgotten fails here. Only
   * {@code sessions} is left out: it holds signed-in laptops, and a grown-up sets those up again.
   */
  @Test
  void everyCollectionIsBackedUpExceptSignedInLaptops() throws Exception {
    final Set<String> expected = new TreeSet<>(mongo.getCollectionNames());
    final ClassPathScanningCandidateComponentProvider scanner =
        new ClassPathScanningCandidateComponentProvider(false);
    scanner.addIncludeFilter(new AnnotationTypeFilter(
        org.springframework.data.mongodb.core.mapping.Document.class));
    for (final BeanDefinition found
        : scanner.findCandidateComponents("com.simonrowe.brainwave")) {
      expected.add(AnnotatedElementUtils.getMergedAnnotation(
          Class.forName(found.getBeanClassName()),
          org.springframework.data.mongodb.core.mapping.Document.class).collection());
    }
    assertThat(expected).contains("stickers", "attempts", "points", "sessions");
    expected.remove("sessions");

    assertThat(BrainwaveArchive.COLLECTIONS).containsExactlyInAnyOrderElementsOf(expected);
  }

  @Test
  void albumPointsAndRecordingsComeBackWithTheirIndexes() throws Exception {
    BrainwaveArchive.COLLECTIONS.forEach(name -> mongo.getCollection(name).insertOne(
        new Document("_id", name + "-row").append("childId", "pip").append("ownerSubject", "a")));
    mongo.getCollection("removals").deleteMany(new Document());
    final Path media = Files.createDirectories(Path.of(archive.mediaPath()));
    Files.write(media.resolve(CLIP), new byte[] {1, 2, 3});
    zip = backups.createLocalBackup();

    BrainwaveArchive.COLLECTIONS.forEach(mongo::dropCollection);
    Files.delete(media.resolve(CLIP));
    restores.restoreCollections(zip);
    restores.restoreBrainwaveMedia(zip);

    BrainwaveArchive.COLLECTIONS.stream().filter(name -> !name.equals("removals"))
        .forEach(name -> assertThat(mongo.getCollection(name).countDocuments()).as(name)
            .isEqualTo(1));
    assertThat(Files.readAllBytes(media.resolve(CLIP))).containsExactly(1, 2, 3);
    assertThat(mongo.indexOps("families").getIndexInfo())
        .filteredOn(IndexInfo::isUnique).extracting(IndexInfo::getName)
        .contains("idx_brainwave_family_owner");
    try (ZipFile file = new ZipFile(zip.toFile())) {
      assertThat(file.stream().map(entry -> entry.getName()).toList())
          .contains("databases/brainwave/collections/stickers.json", "brainwave-media/" + CLIP)
          .doesNotContain("databases/brainwave/collections/sessions.json");
    }
  }

  @Test
  void childRemovedSinceTheBackupStaysRemoved() throws Exception {
    mongo.getCollection("children").insertOne(new Document("_id", "pip"));
    mongo.getCollection("stickers").insertOne(
        new Document("_id", "pip:eight").append("childId", "pip"));
    mongo.getCollection("stickers").insertOne(
        new Document("_id", "ziggy:eight").append("childId", "ziggy"));
    zip = backups.createLocalBackup();

    mongo.getCollection("children").deleteMany(new Document());
    mongo.getCollection("removals").insertOne(new Document("_id", "pip"));
    restores.restoreCollections(zip);

    assertThat(mongo.getCollection("children").countDocuments()).isZero();
    assertThat(mongo.getCollection("stickers").find().map(row -> row.getString("_id"))
        .into(new java.util.ArrayList<>())).containsExactly("ziggy:eight");
    assertThat(mongo.getCollection("removals").countDocuments()).isEqualTo(1);
  }

  @Test
  void backupFromBeforeBrainwaveLeavesTheAlbumAlone() {
    mongo.getCollection("stickers").insertOne(new Document("_id", "pip:eight"));

    archive.restore(Map.<String, List<Document>>of());

    assertThat(mongo.getCollection("stickers").countDocuments()).isEqualTo(1);
  }
}
