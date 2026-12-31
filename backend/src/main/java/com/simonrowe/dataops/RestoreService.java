package com.simonrowe.dataops;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import com.simonrowe.brainwave.BrainwaveArchive;
import com.simonrowe.aggregation.newsletter.NewsletterCandidate;
import com.simonrowe.coparent.assistant.AssistantProposalBatch;
import com.simonrowe.coparent.model.LearningEmail;
import com.simonrowe.homepage.HomePage;
import com.simonrowe.meals.MealFavourite;
import com.simonrowe.meals.MealIngredient;
import com.simonrowe.meals.MealInventoryEvent;
import com.simonrowe.meals.MealInventoryItem;
import com.simonrowe.meals.MealMcpToken;
import com.simonrowe.meals.MealRating;
import com.simonrowe.meals.MealRecipe;
import com.simonrowe.meals.MealShoppingMark;
import com.simonrowe.meals.MealTemplate;
import com.simonrowe.meals.MealUpNextItem;
import com.simonrowe.migration.changeunits.V020CreateArticleSummaryIndexes;
import com.simonrowe.migration.changeunits.V022CreatePlatformReleaseIndexes;
import com.simonrowe.migration.changeunits.V029CreateShortLinksAndBackfill;
import com.simonrowe.migration.changeunits.V056CreatePlaylist;
import com.simonrowe.migration.changeunits.V058CreateMeals;
import com.simonrowe.migration.changeunits.V059CreateMealsKitchen;
import com.simonrowe.migration.changeunits.V060CreateMealFavourites;
import com.simonrowe.migration.changeunits.V061CreateSnippets;
import com.simonrowe.migration.changeunits.V062CreateBooks;
import com.simonrowe.playlist.ListeningRecord;
import com.simonrowe.playlist.PlaylistSettings;
import com.simonrowe.migration.changeunits.V040CreateSchoolCollections;
import com.simonrowe.migration.changeunits.V043CreateCoparentCollections;
import com.simonrowe.migration.changeunits.V045CreateCoparentAssistantSchema;
import com.simonrowe.migration.changeunits.V048CreatePortfolioProjects;
import com.simonrowe.migration.changeunits.V049SeedTermTimeProjectPage;
import com.simonrowe.migration.changeunits.V051SeedTldrNewsletterSources;
import com.simonrowe.migration.changeunits.V052CreateCoparentExpenses;
import com.simonrowe.migration.changeunits.V053ReserveInvitedCoparents;
import com.simonrowe.migration.changeunits.V054CreateCoparentStatements;
import com.simonrowe.migration.changeunits.V055CreateCoparentSettlements;
import com.simonrowe.migration.changeunits.V067CreateCoparentSchoolSuggestions;
import com.simonrowe.migration.changeunits.V069CreateCoparentDocuments;
import com.simonrowe.migration.changeunits.V070CreateListeningHistory;
import com.simonrowe.migration.changeunits.V072CreateCoparentContacts;
import com.simonrowe.migration.changeunits.V073CreateCoparentViewers;
import com.simonrowe.migration.changeunits.V074CreateCoparentPasskeys;
import com.simonrowe.migration.changeunits.V075CreateCoparentConcerns;
import com.simonrowe.narration.NarrationRestoreValidator;
import com.simonrowe.school.judge.SchoolJudgement;
import com.simonrowe.school.news.NewsletterSummary;
import com.simonrowe.snippet.Snippet;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.stereotype.Service;

@Service
public class RestoreService {

  private static final Logger LOG = LoggerFactory.getLogger(RestoreService.class);

  // Declared above the collection lists below because those lists reference them in their
  // own initialisers, and a static field cannot be forward-referenced from one.
  private static final String FAVOURITES = "favourites";
  private static final String ARTICLE_SUMMARIES = "article_summaries";
  private static final String PLATFORM_RELEASES = "platform_releases";
  private static final String SHORT_LINKS = "short_links";
  private static final String SCHOOL_DOCUMENTS = "school_documents";
  private static final String SCHOOL_EVENTS = "school_events";
  private static final String SCHOOL_SYNC_STATE = "school_sync_state";
  private static final String SCHOOL_USAGE = "school_usage";
  private static final String SCHOOL_LINKS = "school_links";
  private static final String FAVOURITES_UNIQUE_INDEX = "idx_type_content";
  private static final String FAVOURITES_LIST_INDEX = "idx_type_created";

  private static final List<String> IMPORT_ORDER_INDEPENDENT = List.of(
      "tags", "skills", "profiles", "social_medias", "tourSteps", "media_assets",
      "content_sources", "aggregated_articles", "aggregated_events",
      // favourites hold no @DBRef, but they point at aggregated_articles and
      // aggregated_events by plain id, so they follow both.
      "favourites",
      // Article summaries are the same shape: no @DBRef, one plain articleId pointing at
      // aggregated_articles, so they follow it here rather than in the ordered list.
      ARTICLE_SUMMARIES,
      // Releases reference nothing at all — the _id is a commit SHA — so order is free.
      PLATFORM_RELEASES,
      // Short links hold no @DBRef and point at blogs, articles and events by plain id,
      // so order is free here too. They must be restored: the slugs are in URLs already
      // pasted elsewhere, and nothing recreates a lost one with the same value.
      SHORT_LINKS,
      // The playlist points at articles and blogs by plain id and holds no @DBRef, so order
      // is free. Its order, progress and "listened" marks are what someone chose and heard.
      V056CreatePlaylist.COLLECTION,
      PlaylistSettings.COLLECTION,
      // Keyed like the playlist, by plain id, so order is free.
      ListeningRecord.COLLECTION,
      // Term Time content references nothing by @DBRef. school_events points at
      // school_documents by plain id for citation, and sync state points at nothing at all,
      // so all three are order-free.
      SCHOOL_DOCUMENTS,
      SCHOOL_EVENTS,
      SCHOOL_SYNC_STATE,
      SCHOOL_USAGE,
      SCHOOL_LINKS,
      // Keyed by school_documents id, but by plain id, so order is free like the rest.
      NewsletterSummary.COLLECTION,
      // Also keyed by plain school_documents id.
      SchoolJudgement.COLLECTION,
      // One document with a fixed id and no references. A backup taken before it existed has
      // no entry for it, and a missing entry is skipped rather than dropped, so the copy
      // already on the target survives such a restore.
      HomePage.COLLECTION,
      // No @DBRef; the unique slug index is put back by the post-import hook below.
      V048CreatePortfolioProjects.COLLECTION,
      // No @DBRef; the unique slug index is put back by the post-import hook below.
      V062CreateBooks.COLLECTION,
      // Points at aggregated_articles by plain id only. Its unique url index, which is what
      // stops a story being read twice, is put back by the post-import hook below.
      NewsletterCandidate.COLLECTION,
      // Meals (spec 053): recipes, standard ingredients and weeks reference each other by plain
      // id only, and the ratings indexes are put back by the post-import hook below. Recipe
      // photos travel separately, as meal-images/.
      MealRecipe.COLLECTION,
      MealIngredient.COLLECTION,
      MealTemplate.COLLECTION,
      MealRating.COLLECTION,
      MealInventoryItem.COLLECTION,
      MealInventoryEvent.COLLECTION,
      MealUpNextItem.COLLECTION,
      MealShoppingMark.COLLECTION,
      // Each person's hearted recipes; its index is put back by the post-import hook below.
      MealFavourite.COLLECTION,
      MealMcpToken.COLLECTION,
      // Snippets (spec 054) point at aggregated_articles by plain id and carry their own copy
      // of the citation, so order is free. Indexes are put back by the post-import hook.
      Snippet.COLLECTION
  );

  private static final List<String> COPARENT_IMPORT_ORDER = List.of(
      V043CreateCoparentCollections.FAMILIES,
      V043CreateCoparentCollections.PARENTS,
      V043CreateCoparentCollections.CHILDREN,
      V043CreateCoparentCollections.INVITATIONS,
      V043CreateCoparentCollections.ONBOARDING,
      V043CreateCoparentCollections.EVENTS,
      V043CreateCoparentCollections.CATEGORIES,
      V043CreateCoparentCollections.SCHEDULE_CHANGES,
      V043CreateCoparentCollections.CONVERSATIONS,
      V043CreateCoparentCollections.AUDITS,
      V052CreateCoparentExpenses.EXPENSES,
      V054CreateCoparentStatements.TRANSACTIONS,
      V054CreateCoparentStatements.UPLOADS,
      V055CreateCoparentSettlements.SETTLEMENTS,
      V067CreateCoparentSchoolSuggestions.SUGGESTIONS,
      V069CreateCoparentDocuments.DOCUMENTS,
      V069CreateCoparentDocuments.OFFERS,
      V069CreateCoparentDocuments.NOTICES,
      V072CreateCoparentContacts.CONTACTS,
      V073CreateCoparentViewers.VIEWERS,
      V074CreateCoparentPasskeys.PASSKEYS,
      LearningEmail.COLLECTION,
      V075CreateCoparentConcerns.CONCERNS,
      AssistantProposalBatch.COLLECTION);

  private static final List<String> IMPORT_ORDER_DEPENDENT = List.of(
      "skill_groups", "jobs", "blogs", "code_examples", "narrations"
  );

  private final MongoTemplate mongoTemplate;
  private final MongoTemplate coparentMongoTemplate;
  private final GoogleDriveService googleDriveService;
  private final DataOperationsService operationsService;
  private final BackupService backupService;
  private final com.simonrowe.search.IndexService indexService;
  private final com.simonrowe.embedding.ElasticsearchBackupService esBackupService;
  private final NarrationRestoreValidator narrationRestoreValidator;
  private final String uploadsPath;
  private final String schoolAttachmentPath;
  private final String coparentReceiptPath;
  private final String coparentDocumentPath;
  private final String coparentConcernPath;
  private final String mealImagePath;
  private final BrainwaveArchive brainwave;

  public RestoreService(
      final MongoTemplate mongoTemplate,
      @Qualifier("coparentMongoTemplate") final MongoTemplate coparentMongoTemplate,
      final GoogleDriveService googleDriveService,
      final DataOperationsService operationsService,
      final BackupService backupService,
      final com.simonrowe.search.IndexService indexService,
      final com.simonrowe.embedding.ElasticsearchBackupService esBackupService,
      final NarrationRestoreValidator narrationRestoreValidator,
      @Value("${uploads.path:backend/uploads/}") final String uploadsPath,
      @Value("${school.attachment-path:school-attachments/}") final String schoolAttachmentPath,
      @Value("${coparent.receipt-path:coparent-receipts/}") final String coparentReceiptPath,
      @Value("${coparent.document-path:coparent-documents/}") final String coparentDocumentPath,
      @Value("${coparent.concern-path:coparent-concerns/}") final String coparentConcernPath,
      @Value("${meals.image-path:meal-images/}") final String mealImagePath,
      final BrainwaveArchive brainwave
  ) {
    this.mongoTemplate = mongoTemplate;
    this.coparentMongoTemplate = coparentMongoTemplate;
    this.googleDriveService = googleDriveService;
    this.operationsService = operationsService;
    this.backupService = backupService;
    this.indexService = indexService;
    this.esBackupService = esBackupService;
    this.narrationRestoreValidator = narrationRestoreValidator;
    this.uploadsPath = uploadsPath;
    this.schoolAttachmentPath = schoolAttachmentPath;
    this.coparentReceiptPath = coparentReceiptPath;
    this.coparentDocumentPath = coparentDocumentPath;
    this.coparentConcernPath = coparentConcernPath;
    this.mealImagePath = mealImagePath;
    this.brainwave = brainwave;
  }

  public void performRestore(final String backupFileId) {
    Path tempZip = null;
    Path localBackup = null;
    // True from the first change to live data until the restore finishes. While it is, the
    // safety copy is the only record of what was there before, so it must not be deleted.
    boolean halfRestored = false;
    try {
      operationsService.updateProgress("Creating safety backup...", 5);
      localBackup = backupService.createLocalBackup();

      operationsService.updateProgress("Downloading backup from Google Drive...", 15);
      tempZip = PrivateTempFiles.create("restore-", ".zip");
      try (var os = new BufferedOutputStream(Files.newOutputStream(tempZip))) {
        googleDriveService.downloadFile(backupFileId, os);
      }

      operationsService.updateProgress("Validating backup archive...", 25);
      validateArchive(tempZip);

      operationsService.updateProgress("Restoring database collections...", 30);
      halfRestored = true;
      restoreCollections(tempZip);

      operationsService.updateProgress("Restoring media files...", 70);
      Path mediaZip = resolveMediaSource(tempZip);
      try {
        restoreMediaFiles(mediaZip);
        restoreSchoolAttachments(tempZip);
        restoreCoparentReceipts(tempZip);
        restoreCoparentDocuments(tempZip);
        restoreCoparentConcerns(tempZip);
        restoreMealImages(tempZip);
        restoreBrainwaveMedia(tempZip);
      } finally {
        if (mediaZip != null && !mediaZip.equals(tempZip)) {
          deleteTempFile(mediaZip);
        }
      }

      operationsService.updateProgress("Validating restored narrations...", 78);
      narrationRestoreValidator.reconcile();

      operationsService.updateProgress("Rebuilding search index...", 80);
      indexService.fullSyncSiteIndex();
      indexService.fullSyncBlogIndex();

      operationsService.updateProgress("Restoring vector embeddings...", 90);
      restoreIndex(tempZip, esBackupService.contentIndexName(), true);
      // Absent from every archive written before Term Time shipped, which is not a problem
      // worth warning about — hence the quieter branch.
      restoreIndex(tempZip, esBackupService.schoolIndexName(), false);

      halfRestored = false;
      operationsService.completeOperation(
          "Data restored successfully. Search index and vector embeddings restored.");

    } catch (Exception ex) {
      LOG.error("Restore failed", ex);
      operationsService.failOperation(halfRestored
          ? """
              Restore failed part way: %s. The data as it was before is saved on the server \
              at %s. Copy it somewhere safe before the backend container is replaced."""
              .formatted(ex.getMessage(), localBackup)
          : "Restore failed: %s. Nothing was changed.".formatted(ex.getMessage()));
    } finally {
      deleteTempFile(tempZip);
      if (halfRestored) {
        LOG.warn("Keeping the pre-restore safety copy at {}", localBackup);
      } else {
        deleteTempFile(localBackup);
      }
    }
  }

  private void validateArchive(final Path zipFile) throws IOException {
    boolean hasManifest = false;
    boolean hasCollections = false;

    try (var zip = new java.util.zip.ZipFile(zipFile.toFile())) {
      var entries = zip.entries();
      while (entries.hasMoreElements()) {
        var entry = entries.nextElement();
        if ("manifest.json".equals(entry.getName())) {
          hasManifest = true;
        }
        if (entry.getName().startsWith("collections/")) {
          hasCollections = true;
        }
      }
    }

    if (!hasManifest || !hasCollections) {
      throw new IllegalArgumentException(
          "Invalid backup archive: missing manifest.json or collections directory");
    }
  }

  /**
   * Index recreation to run after a collection is imported, keyed by collection.
   *
   * <p>A restore drops each collection, and a dropped collection takes its indexes with
   * it. Every index here was created by a Mongock change unit that Mongock has already
   * recorded as executed, so nothing else would ever put them back.
   *
   * <p>A map rather than a chain of {@code if (X.equals(name))} branches: the chain was
   * four deep and had begun to dominate this method's cognitive complexity, and a lookup
   * makes adding the fifth a one-line change in one obvious place.
   *
   * @return collection name to its post-import hook
   */
  private Map<String, Runnable> postImportIndexHooks() {
    return Map.ofEntries(
        Map.entry(FAVOURITES, this::ensureFavouriteIndexes),
        Map.entry(ARTICLE_SUMMARIES, this::ensureArticleSummaryIndexes),
        Map.entry(PLATFORM_RELEASES, this::ensurePlatformReleaseIndexes),
        Map.entry(SHORT_LINKS, this::ensureShortLinkIndexes),
        Map.entry(V056CreatePlaylist.COLLECTION, this::ensurePlaylistIndexes),
        Map.entry(ListeningRecord.COLLECTION, this::ensureListeningHistoryIndexes),
        Map.entry(SCHOOL_DOCUMENTS, this::ensureSchoolIndexes),
        Map.entry(V048CreatePortfolioProjects.COLLECTION, this::ensurePortfolioIndexes),
        Map.entry(V062CreateBooks.COLLECTION, this::ensureBookIndexes),
        Map.entry(NewsletterCandidate.COLLECTION, this::ensureNewsletterCandidateIndexes),
        Map.entry(V049SeedTermTimeProjectPage.MEDIA_COLLECTION, this::ensureMediaIndexes),
        Map.entry(MealRating.COLLECTION, this::ensureMealIndexes),
        Map.entry(MealFavourite.COLLECTION, this::ensureMealIndexes),
        Map.entry(MealMcpToken.COLLECTION, this::ensureMealIndexes),
        Map.entry(Snippet.COLLECTION, this::ensureSnippetIndexes));
  }

  void restoreCollections(final Path zipFile) throws IOException {
    List<String> allCollections = new ArrayList<>();
    allCollections.addAll(IMPORT_ORDER_INDEPENDENT);
    allCollections.addAll(IMPORT_ORDER_DEPENDENT);

    int progress = 30;
    int progressPerCollection = 35 / allCollections.size();

    for (String collectionName : allCollections) {
      operationsService.updateProgress(
          "Restoring collection: " + collectionName, progress);

      String jsonContent = readEntryFromZip(
          zipFile, "collections/" + collectionName + ".json");
      if (jsonContent == null) {
        if ("narrations".equals(collectionName)) {
          mongoTemplate.dropCollection(collectionName);
        }
        LOG.warn("Collection {} not found in backup, skipping", collectionName);
        progress += progressPerCollection;
        continue;
      }

      mongoTemplate.dropCollection(collectionName);

      List<Document> docs = Document.parse("{\"d\":" + jsonContent + "}")
          .getList("d", Document.class);
      if (docs != null && !docs.isEmpty()) {
        mongoTemplate.insert(docs, collectionName);
        LOG.info("Restored {} documents to collection {}",
            docs.size(), collectionName);
      }

      postImportIndexHooks()
          .getOrDefault(collectionName, () -> { })
          .run();

      progress += progressPerCollection;
    }

    restoreCoparentCollections(zipFile);
    restoreBrainwaveCollections(zipFile);
  }

  private void restoreBrainwaveCollections(final Path zipFile) throws IOException {
    final Map<String, List<Document>> backedUp = new LinkedHashMap<>();
    for (final String collection : BrainwaveArchive.COLLECTIONS) {
      final String json = readEntryFromZip(zipFile, BrainwaveArchive.entry(collection));
      if (json != null) {
        backedUp.put(collection,
            Document.parse("{\"d\":" + json + "}").getList("d", Document.class));
      }
    }
    brainwave.restore(backedUp);
  }

  private void restoreCoparentCollections(final Path zipFile) throws IOException {
    boolean restoredAny = false;
    for (String collectionName : COPARENT_IMPORT_ORDER) {
      final String jsonContent = readEntryFromZip(zipFile,
          "databases/coparent/collections/" + collectionName + ".json");
      if (jsonContent == null) {
        continue;
      }
      restoredAny = true;
      coparentMongoTemplate.dropCollection(collectionName);
      final List<Document> docs = Document.parse("{\"d\":" + jsonContent + "}")
          .getList("d", Document.class);
      if (docs != null && !docs.isEmpty()) {
        coparentMongoTemplate.insert(docs, collectionName);
        LOG.info("Restored {} documents to CoParent collection {}", docs.size(), collectionName);
      }
    }
    if (restoredAny) {
      ensureCoparentIndexes();
    }
  }

  /**
   * Recreates the favourites indexes after a restore.
   *
   * <p>{@code dropCollection} takes the collection's indexes with it, and
   * these two were created by change units ({@code V013}, {@code V014}) that
   * Mongock has already recorded as executed — so nothing else would ever put
   * them back. Losing the unique index silently re-admits duplicate favourites,
   * which would then surface as an article appearing twice in one digest.
   *
   * <p>Definitions are kept in step with {@code V014MakeFavouritesGlobal};
   * {@code createIndex} is idempotent for an identical specification.
   * Package-private so the round-trip test can exercise it directly.
   */
  void ensureFavouriteIndexes() {
    mongoTemplate.indexOps(FAVOURITES).createIndex(new Index()
        .named(FAVOURITES_UNIQUE_INDEX)
        .on("type", Sort.Direction.ASC)
        .on("contentId", Sort.Direction.ASC)
        .unique());
    mongoTemplate.indexOps(FAVOURITES).createIndex(new Index()
        .named(FAVOURITES_LIST_INDEX)
        .on("type", Sort.Direction.ASC)
        .on("createdAt", Sort.Direction.DESC));
    LOG.info("Recreated favourites indexes after restore");
  }

  /**
   * Recreates the article-summary indexes after a restore, for the same reason
   * {@link #ensureFavouriteIndexes()} exists: {@code dropCollection} takes the
   * collection's indexes with it, and {@code V020} has already been recorded as
   * executed, so Mongock will never put them back.
   *
   * <p>Definitions live in {@code V020CreateArticleSummaryIndexes} and are called from
   * there rather than restated, so the two cannot drift.
   * Package-private so the round-trip test can exercise it directly.
   */
  void ensureArticleSummaryIndexes() {
    V020CreateArticleSummaryIndexes.createIndexes(mongoTemplate);
    LOG.info("Recreated article summary indexes after restore");
  }

  /**
   * Recreates the platform-release indexes after a restore, for the same reason
   * {@link #ensureFavouriteIndexes()} exists: {@code dropCollection} takes the
   * collection's indexes with it, and {@code V022} has already been recorded as
   * executed, so Mongock will never put them back.
   *
   * <p>Definitions live in {@code V022CreatePlatformReleaseIndexes} and are called from
   * there rather than restated, so the two cannot drift.
   * Package-private so the round-trip test can exercise it directly.
   */
  void ensurePlatformReleaseIndexes() {
    V022CreatePlatformReleaseIndexes.createIndexes(mongoTemplate);
    LOG.info("Recreated platform release indexes after restore");
  }

  /**
   * Recreates the short-link indexes after a restore, for the same reason
   * {@link #ensureFavouriteIndexes()} exists: {@code dropCollection} takes the
   * collection's indexes with it, and {@code V029} has already been recorded as
   * executed, so Mongock will never put them back.
   *
   * <p>The unique {@code (contentType, contentId)} index is the one that matters. Without
   * it a later re-save can mint a second slug for content that already has one, and both
   * addresses then exist — one of them handed out to people who will keep using it.
   *
   * <p>Definitions live in {@code V029CreateShortLinksAndBackfill} and are called from
   * there rather than restated, so the two cannot drift.
   * Package-private so the round-trip test can exercise it directly.
   */
  void ensureShortLinkIndexes() {
    V029CreateShortLinksAndBackfill.createIndexes(mongoTemplate);
    LOG.info("Recreated short link indexes after restore");
  }

  /**
   * Recreates the meals indexes (V058 to V060) after a restore. Package-private so the backup
   * test can exercise it directly.
   */
  void ensureMealIndexes() {
    V058CreateMeals.createIndexes(mongoTemplate);
    V059CreateMealsKitchen.createIndexes(mongoTemplate);
    V060CreateMealFavourites.createIndexes(mongoTemplate);
    LOG.info("Recreated meals indexes after restore");
  }

  /**
   * Recreates the snippet indexes (V061) after a restore. Package-private so the backup test
   * can exercise it directly.
   */
  void ensureSnippetIndexes() {
    V061CreateSnippets.createIndexes(mongoTemplate);
    LOG.info("Recreated snippet indexes after restore");
  }

  /**
   * Recreates the playlist's TTL index after a restore. Without it, items heard months ago
   * would never be removed. Package-private so the backup test can exercise it directly.
   */
  void ensurePlaylistIndexes() {
    V056CreatePlaylist.createIndexes(mongoTemplate);
    LOG.info("Recreated playlist indexes after restore");
  }

  /** V070's index goes with the collection on a restore, and Mongock will not run V070 again. */
  void ensureListeningHistoryIndexes() {
    V070CreateListeningHistory.createIndexes(mongoTemplate);
    LOG.info("Recreated listening history indexes after restore");
  }

  /**
   * The unique slug index is what stops two projects sharing an address, and it goes with the
   * collection when the restore drops it. Mongock will not re-run a recorded change unit.
   */
  void ensureNewsletterCandidateIndexes() {
    V051SeedTldrNewsletterSources.createIndexes(mongoTemplate);
    LOG.info("Recreated newsletter candidate indexes after restore");
  }

  void ensurePortfolioIndexes() {
    V048CreatePortfolioProjects.createIndexes(mongoTemplate);
    LOG.info("Recreated portfolio indexes after restore");
  }

  void ensureBookIndexes() {
    V062CreateBooks.createIndexes(mongoTemplate);
    LOG.info("Recreated reading list indexes after restore");
  }

  /**
   * The unique key on seeded media is what stops a change unit importing a second copy of a file,
   * and it goes with the collection when the restore drops it.
   */
  void ensureMediaIndexes() {
    V049SeedTermTimeProjectPage.createMediaIndexes(mongoTemplate);
    LOG.info("Recreated media indexes after restore");
  }

  private void restoreIndex(final Path tempZip, final String index, final boolean warnIfMissing)
      throws IOException {
    String embeddingsJson = readEntryFromZip(tempZip, "embeddings/" + index + ".json");
    if (embeddingsJson != null) {
      int count = esBackupService.importEmbeddings(index, embeddingsJson);
      LOG.info("Restored {} vector embeddings into {}", count, index);
    } else if (warnIfMissing) {
      LOG.warn("""
          No vector embeddings found in backup for {} — \
          use 'Re-embed Content' from Data Operations to regenerate""", index);
    } else {
      LOG.info("No embeddings for {} in this backup", index);
    }
  }

  /**
   * Recreates the Term Time indexes after a restore, for the same reason the three hooks above
   * exist: {@code dropCollection} takes the collection's indexes with it and Mongock will not
   * re-run an already-recorded change unit.
   *
   * <p>The unique {@code (sourceType, sourceRef)} index is the one that matters here. Without it
   * a re-ingest inserts a second copy of a document it should have updated, and the assistant
   * then retrieves and cites the same newsletter twice.
   *
   * <p>Hooked on {@code school_documents} alone rather than on all three collections: the hook
   * map is keyed by collection and {@code V040} creates every Term Time index in one call, so
   * registering it three times would just run the same idempotent work three times.
   *
   * <p>Definitions live in {@code V040CreateSchoolCollections} and are called from there rather
   * than restated, so the two cannot drift.
   * Package-private so the round-trip test can exercise it directly.
   */
  void ensureSchoolIndexes() {
    V040CreateSchoolCollections.createIndexes(mongoTemplate);
    LOG.info("Recreated school indexes after restore");
  }

  /** Recreates all CoParent indexes after its first restored collection is imported. */
  void ensureCoparentIndexes() {
    V043CreateCoparentCollections.createIndexes(coparentMongoTemplate);
    V045CreateCoparentAssistantSchema.createIndexes(coparentMongoTemplate);
    V052CreateCoparentExpenses.createIndexes(coparentMongoTemplate);
    V053ReserveInvitedCoparents.createIndexes(coparentMongoTemplate);
    V054CreateCoparentStatements.createIndexes(coparentMongoTemplate);
    V055CreateCoparentSettlements.createIndexes(coparentMongoTemplate);
    V067CreateCoparentSchoolSuggestions.createIndexes(coparentMongoTemplate);
    V069CreateCoparentDocuments.createIndexes(coparentMongoTemplate);
    V072CreateCoparentContacts.createIndexes(coparentMongoTemplate);
    V073CreateCoparentViewers.createIndexes(coparentMongoTemplate);
    V074CreateCoparentPasskeys.createIndexes(coparentMongoTemplate);
    V075CreateCoparentConcerns.createIndexes(coparentMongoTemplate);
    LOG.info("Recreated CoParent indexes after restore");
  }

  /**
   * If {@code zipFile} contains uploads/ entries it is returned as-is. Otherwise
   * we read the manifest's {@code mediaSource} field, fetch that backup from
   * Drive, and return a temp file pointing at it. Returns the original file if
   * no upgrade is needed; null if no media is available at all.
   */
  private Path resolveMediaSource(final Path zipFile) throws IOException {
    if (zipHasUploads(zipFile)) {
      return zipFile;
    }
    String manifestJson = readEntryFromZip(zipFile, "manifest.json");
    if (manifestJson == null) {
      return zipFile;
    }
    String mediaSource = extractJsonString(manifestJson, "mediaSource");
    if (mediaSource == null || mediaSource.isBlank()) {
      LOG.info("""
          Backup contains no uploads/ and no mediaSource — \
          uploads dir will be cleared but no media restored""");
      return zipFile;
    }
    LOG.info("Backup references media from prior backup '{}', fetching from Drive",
        mediaSource);
    String folderId = googleDriveService.findOrCreateFolder();
    String sourceFileId = googleDriveService.findFileIdByName(folderId, mediaSource);
    if (sourceFileId == null) {
      throw new IOException("""
          Backup manifest references media source '%s' but that file is not present \
          in Drive backups folder""".formatted(mediaSource));
    }
    Path sourceZip = PrivateTempFiles.create("restore-media-", ".zip");
    try (var os = new BufferedOutputStream(Files.newOutputStream(sourceZip))) {
      googleDriveService.downloadFile(sourceFileId, os);
    }
    return sourceZip;
  }

  private boolean zipHasUploads(final Path zipFile) throws IOException {
    try (var zip = new java.util.zip.ZipFile(zipFile.toFile())) {
      var entries = zip.entries();
      while (entries.hasMoreElements()) {
        var entry = entries.nextElement();
        if (entry.getName().startsWith("uploads/") && !entry.isDirectory()) {
          return true;
        }
      }
    }
    return false;
  }

  private static String extractJsonString(final String json, final String key) {
    String marker = "\"" + key + "\"";
    int k = json.indexOf(marker);
    if (k < 0) {
      return null;
    }
    int colon = json.indexOf(':', k);
    int q1 = json.indexOf('"', colon + 1);
    int q2 = json.indexOf('"', q1 + 1);
    if (q1 < 0 || q2 < 0) {
      return null;
    }
    return json.substring(q1 + 1, q2);
  }

  /**
   * Restores Term Time's PDF attachments.
   *
   * <p>Additive rather than destructive, unlike the media restore: an archive written before
   * attachments existed contains none, and wiping the directory for such an archive would
   * destroy files the backup simply predates. There is no equivalent risk to leaving a stale
   * file behind — it is unreachable unless a document row points at it, and the rows come from
   * the same archive.
   *
   * @param zipFile the backup archive
   * @throws IOException if the archive cannot be read
   */
  private void restoreSchoolAttachments(final Path zipFile) throws IOException {
    restoreDirectoryEntries(zipFile, "school-attachments/", Path.of(schoolAttachmentPath),
        "school attachment");
  }

  /**
   * Restores CoParent expense receipts into their private directory. Additive for the same
   * reason as {@link #restoreSchoolAttachments}: a receipt is reachable only through an
   * expense row, and those rows come from the same archive.
   *
   * @param zipFile the backup archive
   * @throws IOException if the archive cannot be read
   */
  void restoreCoparentReceipts(final Path zipFile) throws IOException {
    restoreDirectoryEntries(zipFile, "coparent-receipts/", Path.of(coparentReceiptPath),
        "CoParent receipt");
  }

  /**
   * Restores CoParent family documents into their private directory. Additive, like receipts:
   * a file is reachable only through a document row, and those rows come from the same archive.
   *
   * @param zipFile the backup archive
   * @throws IOException if the archive cannot be read
   */
  void restoreCoparentDocuments(final Path zipFile) throws IOException {
    restoreDirectoryEntries(zipFile, "coparent-documents/", Path.of(coparentDocumentPath),
        "CoParent document file");
  }

  /**
   * Restores evidence files on the concerns log. Additive, like documents: a file is reachable
   * only through a concern row, and those rows come from the same archive.
   *
   * @param zipFile the backup archive
   * @throws IOException if the archive cannot be read
   */
  void restoreCoparentConcerns(final Path zipFile) throws IOException {
    restoreDirectoryEntries(zipFile, "coparent-concerns/", Path.of(coparentConcernPath),
        "CoParent concern evidence file");
  }

  /**
   * Restores recipe photos. Additive, like receipts: a photo is named by the hash of its bytes,
   * so one already on disk is the same photo, and one no restored recipe points at is harmless.
   *
   * @param zipFile the backup archive
   * @throws IOException if the archive cannot be read
   */
  void restoreMealImages(final Path zipFile) throws IOException {
    restoreDirectoryEntries(zipFile, "meal-images/", Path.of(mealImagePath), "meal image");
  }

  /** Package-private so the backup test can exercise it directly. */
  void restoreBrainwaveMedia(final Path zipFile) throws IOException {
    restoreDirectoryEntries(zipFile, BrainwaveArchive.MEDIA_PREFIX,
        Path.of(brainwave.mediaPath()), "Brainwave recording");
  }

  /** Copies every archive entry under {@code prefix} into {@code dir}, refusing escapes. */
  private void restoreDirectoryEntries(final Path zipFile, final String prefix, final Path dir,
      final String label) throws IOException {
    final Path root = dir.toAbsolutePath().normalize();
    int restored = 0;
    try (var zip = new java.util.zip.ZipFile(zipFile.toFile())) {
      var entries = zip.entries();
      while (entries.hasMoreElements()) {
        var entry = entries.nextElement();
        if (!entry.getName().startsWith(prefix) || entry.isDirectory()) {
          continue;
        }
        final Path target = root.resolve(entry.getName().substring(prefix.length())).normalize();
        // Zip-slip guard: an entry named ../../etc/passwd would otherwise escape the directory.
        if (!target.startsWith(root)) {
          LOG.warn("Skipping {} entry escaping the target directory: {}", label,
              entry.getName());
          continue;
        }
        Files.createDirectories(target.getParent());
        try (var is = zip.getInputStream(entry)) {
          Files.copy(is, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
          restored++;
        }
      }
    }
    if (restored > 0) {
      LOG.info("Restored {} {}(s)", restored, label);
    }
  }

  private void restoreMediaFiles(final Path zipFile) throws IOException {
    Path uploadsDir = Path.of(uploadsPath);

    if (Files.exists(uploadsDir)) {
      try (Stream<Path> walk = Files.walk(uploadsDir)) {
        walk.sorted(java.util.Comparator.reverseOrder())
            .filter(p -> !p.equals(uploadsDir))
            .forEach(p -> {
              try {
                Files.delete(p);
              } catch (IOException ex) {
                LOG.warn("Failed to delete file during restore cleanup: {}", p, ex);
              }
            });
      }
    }

    Files.createDirectories(uploadsDir);

    try (var zip = new java.util.zip.ZipFile(zipFile.toFile())) {
      var entries = zip.entries();
      while (entries.hasMoreElements()) {
        var entry = entries.nextElement();
        if (entry.getName().startsWith("uploads/") && !entry.isDirectory()) {
          String relativePath = entry.getName().substring("uploads/".length());
          Path targetFile = uploadsDir.resolve(relativePath);
          Files.createDirectories(targetFile.getParent());
          try {
            try (var is = zip.getInputStream(entry)) {
              Files.copy(is, targetFile, StandardCopyOption.REPLACE_EXISTING);
            }
          } catch (Exception e) {
            LOG.warn("Failed to extract {}, skipping. Error: {}", entry.getName(), e.getMessage());
          }
        }
      }
    }
  }

  private String readEntryFromZip(final Path zipFile, final String entryName)
      throws IOException {
    try (var zip = new java.util.zip.ZipFile(zipFile.toFile())) {
      var entry = zip.getEntry(entryName);
      if (entry != null) {
        try (var is = zip.getInputStream(entry)) {
          return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
      }
    }
    return null;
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
