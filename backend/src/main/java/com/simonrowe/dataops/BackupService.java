package com.simonrowe.dataops;

import com.simonrowe.brainwave.BrainwaveArchive;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import org.bson.RawBsonDocument;
import org.bson.json.JsonMode;
import org.bson.json.JsonWriterSettings;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Service;

@Service
public class BackupService {

  private static final Logger LOG = LoggerFactory.getLogger(BackupService.class);
  private static final DateTimeFormatter TIMESTAMP_FORMAT =
      DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneOffset.UTC);
  private static final JsonWriterSettings JSON_SETTINGS =
      JsonWriterSettings.builder().outputMode(JsonMode.EXTENDED).indent(true).build();
  private static final Set<String> BACKUP_COLLECTIONS = Set.of(
      "blogs", "tags", "skills", "skill_groups", "jobs",
      "profiles", "social_medias", "tourSteps", "media_assets",
      "code_examples", "aggregated_articles", "aggregated_events",
      "content_sources", "favourites", "narrations",
      // Generated article summaries cost an LLM call each, so a backup that skipped them
      // would silently discard paid-for content on the next restore.
      "article_summaries",
      // Release notes on /status are the same: one LLM call per release. And the history is
      // re-read from GitHub only 50 commits deep, so a restore without this collection could
      // never get back any entry older than that.
      "platform_releases",
      // Share slugs are already pasted into other people's Slack channels and LinkedIn
      // posts. A restore that dropped them would break URLs that exist in the wild, and
      // re-minting would produce different values — nothing recreates a lost slug.
      "short_links",
      // The shared playlist: its order, where each item was left, and what has been heard.
      // Nothing re-derives any of it.
      "playlist_items", "playlist_settings",
      // What was listened to, and when. The playlist forgets a listened item after 30 days, so
      // once it has, this is the only record of the admin dashboard's weekly "listened" count.
      "listening_history",
      // Term Time. school_documents retains the original text of restricted items so the
      // classifier can be changed without re-reading the mailbox — and Gmail guarantees no
      // retention window for its incremental cursor, so that re-read may simply not be
      // available. Losing this collection is not recoverable by re-ingesting.
      "school_documents", "school_events", "school_sync_state",
      // Spend history. Not reconstructable: the provider bills in aggregate and
      // these rows are the only per-call record that exists.
      "school_usage",
      // Fetch/ignore decisions on links found in email. Losing these re-offers every
      // link already declined, which is the one outcome that makes the queue useless.
      "school_links",
      // Newsletter summaries cost a model call each, and the page shows a newsletter with no
      // summary until the hourly run gets to it, at most three an hour.
      "school_newsletter_summaries",
      // What the publication judge decided and why. Nothing re-derives a model's past answer,
      // and without it the admin page could no longer show which decisions were automatic.
      "school_judgements",
      // The home page hero's copy, edited in the CMS. Nothing re-derives it: without it a
      // restore silently falls back to the built-in default wording.
      "home_page",
      // Portfolio projects, edited in the CMS. A lost row loses its copy and its order.
      "portfolio_projects",
      // The Reading list, edited in the CMS. A lost row loses its copy, notes and order.
      "books",
      // The newsletter review queue's decisions. Without them every story already dismissed
      // or promoted inside the mailbox look-back window would be offered again.
      "newsletter_candidates",
      // Meals (spec 053). Ratings exist nowhere else. The recipes could be re-imported, but the
      // books' bundles are not kept and every correction since would be lost.
      "meal_recipes", "meal_ingredients", "meal_plan_templates", "meal_ratings",
      "meal_inventory", "meal_inventory_events", "meal_up_next", "meal_shopping",
      // Each person's hearted recipes. Nothing re-derives them.
      "meal_favourites",
      // Only token hashes: kept so a restore does not break the token in Claude Code's config.
      "meal_mcp_tokens",
      // Passages kept from summaries, with hand-written notes and tags (spec 054). Nothing
      // re-derives them: a regenerated summary would not even contain the same words.
      "snippets"
  );
  private static final Set<String> COPARENT_BACKUP_COLLECTIONS = Set.of(
      "families", "parents", "children", "invitations", "onboardingstates", "events",
      "eventcategories", "schedulechangerequests", "conversations", "audits", "expenses",
      // Statement fingerprints are what stop a re-uploaded statement being suggested, or logged,
      // a second time, so a restore without them would offer every old transaction again.
      "statement_transactions", "statement_uploads",
      // Settle-ups: the payments that paid expenses back, which the expenses point at.
      "expense_settlements",
      // School events offered to a family, and what they decided. A dismissed one is the only
      // record that a parent said no, so a restore without it would offer them all again.
      "school_event_suggestions",
      // The document library (spec 057): the documents, the From school ledger (a dismissed
      // letter is the only record a parent said no) and the emails waiting to be sent.
      "documents", "document_school_offers", "document_notices",
      // The children's contacts (spec 058), typed in by parents and kept nowhere else.
      "contacts",
      // Family viewers (spec 059): who a parent let see the family, and what they may see.
      "family_viewers",
      // Passkeys hold public keys only. Without them a restore would lock every parent out
      // until they signed in afresh and added one again. Their challenges and unlock sessions
      // last minutes or hours and are deliberately not kept.
      "passkeys",
      // A parent's private concerns log, written by them and kept nowhere else.
      "concerns",
      // Who turned the weekly learning email off, and who has had this week's.
      "learning_emails",
      // Quick add suggestions still waiting for a parent to approve them. They expire after a
      // week, and the restored expiry index removes any that have by the time of a restore.
      "assistantproposalbatches"
  );

  /** Writes every file under {@code dir} into the archive below {@code prefix}. */
  static void exportDirectory(final ZipOutputStream zos, final Path dir,
      final String prefix) throws IOException {
    if (!Files.isDirectory(dir)) {
      return;
    }
    try (Stream<Path> walk = Files.walk(dir)) {
      for (Path file : walk.filter(Files::isRegularFile).toList()) {
        zos.putNextEntry(new ZipEntry(prefix + dir.relativize(file)));
        Files.copy(file, zos);
        zos.closeEntry();
      }
    }
  }

  /**
   * Writes every private file store into the archive. Both the nightly backup and the
   * pre-restore safety copy call this, so a store added here is in both.
   */
  private void exportStoredFiles(final ZipOutputStream zos) throws IOException {
    // Term Time's PDF attachments. Not recoverable by re-ingesting: Gmail guarantees no
    // retention window for its incremental cursor, and a message can be deleted from the
    // mailbox entirely. The extracted text lives in Mongo, but the original does not.
    exportDirectory(zos, Path.of(schoolAttachmentPath), "school-attachments/");
    // CoParent expense receipts. Not re-derivable from anything: the bytes exist only here.
    exportDirectory(zos, Path.of(coparentReceiptPath), "coparent-receipts/");
    // CoParent family documents: passports, certificates, care plans. Not re-derivable.
    exportDirectory(zos, Path.of(coparentDocumentPath), "coparent-documents/");
    // Evidence on the concerns log: screenshots, photos, voice notes. Not re-derivable.
    exportDirectory(zos, Path.of(coparentConcernPath), "coparent-concerns/");
    // Recipe photos. The bundles they came from are not kept anywhere.
    exportDirectory(zos, Path.of(mealImagePath), "meal-images/");
    // Brainwave's voice recordings. Making them again would cost weeks of voice allowance.
    exportDirectory(zos, Path.of(brainwave.mediaPath()), BrainwaveArchive.MEDIA_PREFIX);
  }

  private void exportBrainwave(final ZipOutputStream zos,
      final Map<String, Integer> collectionCounts) throws IOException {
    for (final String collection : BrainwaveArchive.COLLECTIONS) {
      exportCollection(zos, brainwave.databaseName(), collection,
          BrainwaveArchive.entry(collection), "brainwave." + collection, collectionCounts);
    }
  }

  private void exportIndex(final ZipOutputStream zos, final String index) {
    try {
      String embeddingsJson = esBackupService.exportEmbeddings(index);
      zos.putNextEntry(new ZipEntry("embeddings/" + index + ".json"));
      zos.write(embeddingsJson.getBytes(StandardCharsets.UTF_8));
      zos.closeEntry();
    } catch (Exception ex) {
      LOG.warn("Failed to export embeddings for index {}, skipping: {}", index, ex.getMessage());
    }
  }

  private final MongoClient mongoClient;
  private final String databaseName;
  private final String coparentDatabaseName;
  private final GoogleDriveService googleDriveService;
  private final DataOperationsService operationsService;
  private final com.simonrowe.embedding.ElasticsearchBackupService esBackupService;
  private final String uploadsPath;
  private final String schoolAttachmentPath;
  private final String coparentReceiptPath;
  private final String coparentDocumentPath;
  private final String coparentConcernPath;
  private final String mealImagePath;
  private final BrainwaveArchive brainwave;

  public BackupService(
      final MongoClient mongoClient,
      final MongoTemplate mongoTemplate,
      @Qualifier("coparentMongoTemplate") final MongoTemplate coparentMongoTemplate,
      final GoogleDriveService googleDriveService,
      final DataOperationsService operationsService,
      final com.simonrowe.embedding.ElasticsearchBackupService esBackupService,
      @Value("${uploads.path:backend/uploads/}") final String uploadsPath,
      @Value("${school.attachment-path:school-attachments/}") final String schoolAttachmentPath,
      @Value("${coparent.receipt-path:coparent-receipts/}") final String coparentReceiptPath,
      @Value("${coparent.document-path:coparent-documents/}") final String coparentDocumentPath,
      @Value("${coparent.concern-path:coparent-concerns/}") final String coparentConcernPath,
      @Value("${meals.image-path:meal-images/}") final String mealImagePath,
      final BrainwaveArchive brainwave
  ) {
    this.mongoClient = mongoClient;
    this.databaseName = mongoTemplate.getDb().getName();
    this.coparentDatabaseName = coparentMongoTemplate.getDb().getName();
    this.googleDriveService = googleDriveService;
    this.operationsService = operationsService;
    this.esBackupService = esBackupService;
    this.uploadsPath = uploadsPath;
    this.schoolAttachmentPath = schoolAttachmentPath;
    this.coparentReceiptPath = coparentReceiptPath;
    this.coparentDocumentPath = coparentDocumentPath;
    this.coparentConcernPath = coparentConcernPath;
    this.mealImagePath = mealImagePath;
    this.brainwave = brainwave;
  }

  /**
   * Runs a full, self-contained backup (all collections + media + embeddings)
   * and uploads it to Google Drive.
   *
   * @return {@code true} if the backup completed and uploaded successfully
   */
  public boolean performBackup() {
    Path tempFile = null;
    try {
      operationsService.updateProgress("Exporting database collections...", 10);
      String timestamp = TIMESTAMP_FORMAT.format(Instant.now());
      String fileName = "backup-" + timestamp + ".zip";
      tempFile = PrivateTempFiles.create("backup-", ".zip");

      Map<String, Integer> collectionCounts = new LinkedHashMap<>();
      int mediaFileCount = 0;
      int narrationAudioFileCount = 0;

      String folderId = googleDriveService.findOrCreateFolder();

      try (OutputStream fos = new BufferedOutputStream(Files.newOutputStream(tempFile));
           ZipOutputStream zos = new ZipOutputStream(fos)) {

        int progress = 10;
        int progressPerCollection = 50 / BACKUP_COLLECTIONS.size();

        for (String collectionName : BACKUP_COLLECTIONS) {
          operationsService.updateProgress(
              "Exporting collection: " + collectionName, progress);
          MongoDatabase db = mongoClient.getDatabase(databaseName);
          MongoCollection<RawBsonDocument> collection =
              db.getCollection(collectionName, RawBsonDocument.class);
          List<RawBsonDocument> docs = collection.find().into(new ArrayList<>());
          collectionCounts.put(collectionName, docs.size());

          StringBuilder sb = new StringBuilder();
          sb.append("[\n");
          for (int i = 0; i < docs.size(); i++) {
            if (i > 0) {
              sb.append(",\n");
            }
            sb.append(docs.get(i).toJson(JSON_SETTINGS));
          }
          sb.append("\n]");

          zos.putNextEntry(new ZipEntry("collections/" + collectionName + ".json"));
          zos.write(sb.toString().getBytes(StandardCharsets.UTF_8));
          zos.closeEntry();

          progress += progressPerCollection;
        }

        for (String collectionName : COPARENT_BACKUP_COLLECTIONS) {
          exportCollection(zos, coparentDatabaseName, collectionName,
              "databases/coparent/collections/" + collectionName + ".json",
              "coparent." + collectionName, collectionCounts);
        }
        exportBrainwave(zos, collectionCounts);

        operationsService.updateProgress("Adding media files...", 60);
        Path uploadsDir = Path.of(uploadsPath);
        if (Files.exists(uploadsDir) && Files.isDirectory(uploadsDir)) {
          List<Path> mediaFiles;
          try (Stream<Path> walk = Files.walk(uploadsDir)) {
            mediaFiles = walk.filter(Files::isRegularFile).toList();
          }
          mediaFileCount = mediaFiles.size();
          narrationAudioFileCount = (int) mediaFiles.stream()
              .filter(path -> uploadsDir.relativize(path).startsWith("narrations"))
              .count();
          for (Path mediaFile : mediaFiles) {
            String entryPath = "uploads/" + uploadsDir.relativize(mediaFile);
            zos.putNextEntry(new ZipEntry(entryPath));
            Files.copy(mediaFile, zos);
            zos.closeEntry();
          }
        }

        operationsService.updateProgress("Adding stored files...", 68);
        exportStoredFiles(zos);

        operationsService.updateProgress("Exporting vector embeddings...", 70);
        // Two indexes, each its own entry. The entry name has always carried the index name,
        // so an archive written before Term Time existed simply lacks the second file and
        // restores fine — no manifest version bump needed.
        exportIndex(zos, esBackupService.contentIndexName());
        exportIndex(zos, esBackupService.schoolIndexName());

        operationsService.updateProgress("Writing manifest...", 75);
        String manifest = buildManifest(timestamp, collectionCounts, mediaFileCount,
            narrationAudioFileCount);
        zos.putNextEntry(new ZipEntry("manifest.json"));
        zos.write(manifest.getBytes(StandardCharsets.UTF_8));
        zos.closeEntry();
      }

      operationsService.updateProgress("Uploading to Google Drive...", 80);
      long fileSize = Files.size(tempFile);
      try (var is = Files.newInputStream(tempFile)) {
        googleDriveService.uploadFile(folderId, fileName, is, fileSize,
            (sent, total) -> {
              int percent = total > 0 ? 80 + (int) ((sent * 15L) / total) : 80;
              if (percent > 95) {
                percent = 95;
              }
              operationsService.updateProgress(
                  String.format("Uploading to Google Drive... %d%% (%s / %s)",
                      total > 0 ? (int) ((sent * 100L) / total) : 0,
                      BackupMetadata.formatFileSize(sent),
                      BackupMetadata.formatFileSize(total)),
                  percent);
            });
      }

      int totalDocs = collectionCounts.values().stream()
          .mapToInt(Integer::intValue).sum();
      String summary = String.format(
          """
          %d collections, %d documents, %d media files backed up; \
          %d narrations, %d narration audio files and %d article summaries (%s)""",
          collectionCounts.size(), totalDocs, mediaFileCount,
          collectionCounts.getOrDefault("narrations", 0), narrationAudioFileCount,
          collectionCounts.getOrDefault("article_summaries", 0),
          BackupMetadata.formatFileSize(fileSize));
      operationsService.completeOperation(summary);
      return true;

    } catch (Exception ex) {
      LOG.error("Backup failed", ex);
      operationsService.failOperation("Backup failed: " + ex.getMessage());
      return false;
    } finally {
      deleteTempFile(tempFile);
    }
  }

  /**
   * Copies the live data to a temporary file before a restore replaces it.
   *
   * <p>It holds every collection and stored file the nightly backup does, and a manifest, so
   * the ordinary restore accepts it. Vector embeddings are left out: they can be made again
   * from the collections.
   *
   * @return the archive, which the caller must delete once it is not needed
   * @throws IOException if the copy cannot be written, in which case no file is left behind
   */
  public Path createLocalBackup() throws IOException {
    Path tempFile = PrivateTempFiles.create("pre-restore-backup-", ".zip");
    try {
      writeLocalBackup(tempFile);
    } catch (IOException | RuntimeException ex) {
      deleteTempFile(tempFile);
      throw ex;
    }
    LOG.info("Created local pre-restore backup at {}", tempFile);
    return tempFile;
  }

  private void writeLocalBackup(final Path tempFile) throws IOException {
    final String timestamp = TIMESTAMP_FORMAT.format(Instant.now());
    final Map<String, Integer> collectionCounts = new LinkedHashMap<>();
    int mediaFileCount = 0;
    int narrationAudioFileCount = 0;

    try (OutputStream fos = new BufferedOutputStream(Files.newOutputStream(tempFile));
         ZipOutputStream zos = new ZipOutputStream(fos)) {

      for (String collectionName : BACKUP_COLLECTIONS) {
        exportCollection(zos, databaseName, collectionName,
            "collections/" + collectionName + ".json", collectionName, collectionCounts);
      }
      for (String collectionName : COPARENT_BACKUP_COLLECTIONS) {
        exportCollection(zos, coparentDatabaseName, collectionName,
            "databases/coparent/collections/" + collectionName + ".json",
            "coparent." + collectionName, collectionCounts);
      }
      exportBrainwave(zos, collectionCounts);

      Path uploadsDir = Path.of(uploadsPath);
      if (Files.exists(uploadsDir) && Files.isDirectory(uploadsDir)) {
        List<Path> mediaFiles;
        try (Stream<Path> walk = Files.walk(uploadsDir)) {
          mediaFiles = walk.filter(Files::isRegularFile).toList();
        }
        mediaFileCount = mediaFiles.size();
        narrationAudioFileCount = (int) mediaFiles.stream()
            .filter(path -> uploadsDir.relativize(path).startsWith("narrations"))
            .count();
        for (Path mediaFile : mediaFiles) {
          String entryPath = "uploads/" + uploadsDir.relativize(mediaFile);
          zos.putNextEntry(new ZipEntry(entryPath));
          Files.copy(mediaFile, zos);
          zos.closeEntry();
        }
      }
      exportStoredFiles(zos);

      zos.putNextEntry(new ZipEntry("manifest.json"));
      zos.write(buildManifest(timestamp, collectionCounts, mediaFileCount,
          narrationAudioFileCount).getBytes(StandardCharsets.UTF_8));
      zos.closeEntry();
    }
  }

  private void exportCollection(
      final ZipOutputStream zos,
      final String sourceDatabase,
      final String collectionName,
      final String entryName,
      final String countKey,
      final Map<String, Integer> collectionCounts) throws IOException {
    final MongoCollection<RawBsonDocument> collection = mongoClient.getDatabase(sourceDatabase)
        .getCollection(collectionName, RawBsonDocument.class);
    final List<RawBsonDocument> docs = collection.find().into(new ArrayList<>());
    collectionCounts.put(countKey, docs.size());
    final StringBuilder json = new StringBuilder("[\n");
    for (int index = 0; index < docs.size(); index++) {
      if (index > 0) {
        json.append(",\n");
      }
      json.append(docs.get(index).toJson(JSON_SETTINGS));
    }
    json.append("\n]");
    zos.putNextEntry(new ZipEntry(entryName));
    zos.write(json.toString().getBytes(StandardCharsets.UTF_8));
    zos.closeEntry();
  }

  private String buildManifest(final String timestamp,
      final Map<String, Integer> collectionCounts,
      final int mediaFileCount,
      final int narrationAudioFileCount) {
    StringBuilder sb = new StringBuilder();
    sb.append("{\n");
    sb.append("  \"version\": \"1.1\",\n");
    sb.append("  \"createdAt\": \"").append(Instant.now()).append("\",\n");
    sb.append("  \"databaseName\": \"").append(databaseName).append("\",\n");
    sb.append("  \"coparentDatabaseName\": \"")
        .append(coparentDatabaseName).append("\",\n");
    sb.append("  \"collectionCount\": ").append(collectionCounts.size()).append(",\n");
    sb.append("  \"mediaFileCount\": ").append(mediaFileCount).append(",\n");
    sb.append("  \"narrationCount\": ")
        .append(collectionCounts.getOrDefault("narrations", 0)).append(",\n");
    sb.append("  \"narrationAudioFileCount\": ")
        .append(narrationAudioFileCount).append(",\n");
    sb.append("  \"articleSummaryCount\": ")
        .append(collectionCounts.getOrDefault("article_summaries", 0)).append(",\n");
    sb.append("  \"collections\": {\n");
    int i = 0;
    for (Map.Entry<String, Integer> entry : collectionCounts.entrySet()) {
      sb.append("    \"").append(entry.getKey()).append("\": ").append(entry.getValue());
      if (i < collectionCounts.size() - 1) {
        sb.append(",");
      }
      sb.append("\n");
      i++;
    }
    sb.append("  }\n");
    sb.append("}\n");
    return sb.toString();
  }

  private void deleteTempFile(final Path file) {
    if (file != null) {
      try {
        Files.deleteIfExists(file);
      } catch (IOException ex) {
        LOG.warn("Failed to delete temp file: {}", file, ex);
      }
    }
  }
}
