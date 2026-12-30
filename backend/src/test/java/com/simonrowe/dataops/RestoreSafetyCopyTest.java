package com.simonrowe.dataops;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mongodb.client.MongoClient;
import com.simonrowe.brainwave.BrainwaveArchive;
import com.simonrowe.embedding.ElasticsearchBackupService;
import com.simonrowe.narration.NarrationRestoreValidator;
import com.simonrowe.search.IndexService;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import org.bson.RawBsonDocument;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.data.mongodb.core.MongoTemplate;

/**
 * The copy of live data made before a restore. It used to be deleted even when the restore
 * failed half way, while the error said it existed, and it held no private files.
 */
class RestoreSafetyCopyTest {

  @TempDir
  private Path temp;

  private final GoogleDriveService drive = mock(GoogleDriveService.class);
  private final DataOperationsService operations = mock(DataOperationsService.class);
  private final BackupService backups = mock(BackupService.class);
  private final IndexService index = mock(IndexService.class);
  private Path safetyCopy;

  @BeforeEach
  void safetyCopy() throws IOException {
    safetyCopy = Files.writeString(temp.resolve("safety.zip"), "the data as it was");
    when(backups.createLocalBackup()).thenReturn(safetyCopy);
  }

  @Test
  void isKeptAndNamedWhenTheRestoreFailsPartWay() throws IOException {
    driveHolds("manifest.json", "collections/blogs.json");
    doThrow(new IllegalStateException("search is down")).when(index).fullSyncSiteIndex();

    restoreService().performRestore("backup-id");

    assertThat(safetyCopy).exists();
    assertThat(failure()).contains("part way", "search is down", safetyCopy.toString());
  }

  @Test
  void isDeletedWhenTheArchiveIsRefusedBeforeAnythingChanged() throws IOException {
    driveHolds("collections/blogs.json");

    restoreService().performRestore("backup-id");

    assertThat(safetyCopy).doesNotExist();
    assertThat(failure()).contains("Nothing was changed");
  }

  @Test
  void isDeletedOnceTheRestoreHasFinished() throws IOException {
    driveHolds("manifest.json", "collections/blogs.json");

    restoreService().performRestore("backup-id");

    verify(operations, never()).failOperation(any());
    verify(operations).completeOperation(any());
    assertThat(safetyCopy).doesNotExist();
  }

  @Test
  void holdsEveryPrivateFileAndIsAnArchiveTheRestoreAccepts() throws IOException {
    final String[] stores = {"uploads", "school-attachments", "coparent-receipts",
        "coparent-documents", "coparent-concerns", "meal-images"};
    for (final String store : stores) {
      Files.createDirectories(temp.resolve(store).resolve("family"));
      Files.writeString(temp.resolve(store).resolve("family").resolve("file"), store);
    }

    final Path copy = realBackupService().createLocalBackup();
    try (ZipFile zip = new ZipFile(copy.toFile())) {
      for (final String store : stores) {
        final ZipEntry entry = zip.getEntry(store + "/family/file");
        assertThat(entry).as(store).isNotNull();
        assertThat(zip.getInputStream(entry)).as(store).hasContent(store);
      }
    }

    when(backups.createLocalBackup()).thenReturn(safetyCopy);
    doAnswer(call -> Files.copy(copy, call.<OutputStream>getArgument(1)))
        .when(drive).downloadFile(eq("safety-copy"), any());
    try {
      for (final String store : stores) {
        Files.delete(temp.resolve(store).resolve("family").resolve("file"));
      }
      restoreService().performRestore("safety-copy");
      verify(operations, never()).failOperation(any());
      for (final String store : stores) {
        assertThat(temp.resolve(store).resolve("family").resolve("file"))
            .as(store).hasContent(store);
      }
    } finally {
      Files.deleteIfExists(copy);
    }
  }

  private String failure() {
    final ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
    verify(operations).failOperation(message.capture());
    return message.getValue();
  }

  private void driveHolds(final String... entries) throws IOException {
    doAnswer(call -> {
      final ZipOutputStream zos = new ZipOutputStream(call.<OutputStream>getArgument(1));
      for (final String entry : entries) {
        zos.putNextEntry(new ZipEntry(entry));
        zos.write((entry.endsWith("manifest.json") ? "{}" : "[]")
            .getBytes(StandardCharsets.UTF_8));
        zos.closeEntry();
      }
      zos.finish();
      return null;
    }).when(drive).downloadFile(eq("backup-id"), any());
  }

  private String path(final String store) {
    return temp.resolve(store).toString();
  }

  /** Every collection is empty: this class is about the files, not the records. */
  private BackupService realBackupService() {
    final MongoClient mongo = mock(MongoClient.class, RETURNS_DEEP_STUBS);
    when(mongo.getDatabase(any()).getCollection(any(), eq(RawBsonDocument.class)).find()
        .into(any())).thenAnswer(call -> call.getArgument(0));
    return new BackupService(mongo,
        mock(MongoTemplate.class, RETURNS_DEEP_STUBS),
        mock(MongoTemplate.class, RETURNS_DEEP_STUBS), drive, operations,
        mock(ElasticsearchBackupService.class), path("uploads"), path("school-attachments"),
        path("coparent-receipts"), path("coparent-documents"), path("coparent-concerns"),
        path("meal-images"), brainwave());
  }

  private RestoreService restoreService() {
    return new RestoreService(mock(MongoTemplate.class, RETURNS_DEEP_STUBS),
        mock(MongoTemplate.class, RETURNS_DEEP_STUBS), drive, operations, backups, index,
        mock(ElasticsearchBackupService.class), mock(NarrationRestoreValidator.class),
        path("uploads"), path("school-attachments"), path("coparent-receipts"),
        path("coparent-documents"), path("coparent-concerns"), path("meal-images"),
        brainwave());
  }

  private BrainwaveArchive brainwave() {
    return new BrainwaveArchive(mock(MongoTemplate.class, RETURNS_DEEP_STUBS),
        path("brainwave-media"));
  }
}
