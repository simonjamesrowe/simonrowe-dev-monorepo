package com.simonrowe.dataops;

import static org.assertj.core.api.Assertions.assertThat;

import com.simonrowe.AbstractIntegrationTest;
import com.simonrowe.coparent.assistant.AssistantProposalBatch;
import com.simonrowe.coparent.model.LearningEmail;
import com.simonrowe.migration.changeunits.V043CreateCoparentCollections;
import com.simonrowe.migration.changeunits.V052CreateCoparentExpenses;
import com.simonrowe.migration.changeunits.V054CreateCoparentStatements;
import com.simonrowe.migration.changeunits.V055CreateCoparentSettlements;
import com.simonrowe.migration.changeunits.V067CreateCoparentSchoolSuggestions;
import com.simonrowe.migration.changeunits.V069CreateCoparentDocuments;
import com.simonrowe.migration.changeunits.V072CreateCoparentContacts;
import com.simonrowe.migration.changeunits.V073CreateCoparentViewers;
import com.simonrowe.migration.changeunits.V074CreateCoparentPasskeys;
import com.simonrowe.migration.changeunits.V075CreateCoparentConcerns;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.data.mongodb.core.MongoTemplate;

/** Guards backup coverage and post-restore indexes for private CoParent records. */
class CoparentBackupCoverageTest extends AbstractIntegrationTest {

  private static final List<String> COLLECTIONS = List.of(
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
      V075CreateCoparentConcerns.CONCERNS,
      LearningEmail.COLLECTION,
      AssistantProposalBatch.COLLECTION);

  @Autowired
  @Qualifier("coparentMongoTemplate")
  private MongoTemplate mongoTemplate;

  @Autowired
  private RestoreService restoreService;

  @Autowired
  private BackupService backupService;

  @AfterEach
  void cleanCollections() {
    COLLECTIONS.forEach(mongoTemplate::dropCollection);
  }

  @Test
  void everyCoparentCollectionIsBackedUpAndRestored() throws ReflectiveOperationException {
    assertThat(collections(BackupService.class, "BACKUP_COLLECTIONS"))
        .doesNotContainAnyElementsOf(COLLECTIONS);
    assertThat(collections(BackupService.class, "COPARENT_BACKUP_COLLECTIONS"))
        .containsAll(COLLECTIONS);
    assertThat(collections(RestoreService.class, "COPARENT_IMPORT_ORDER"))
        .containsAll(COLLECTIONS);
    // A passkey challenge lasts five minutes and an unlock a few hours; neither is restored.
    assertThat(collections(BackupService.class, "COPARENT_BACKUP_COLLECTIONS"))
        .doesNotContain(V074CreateCoparentPasskeys.CHALLENGES, V074CreateCoparentPasskeys.UNLOCKS);
  }

  /**
   * Finds the collections itself, so one added later that nobody put in the backup fails here
   * instead of going quietly unbacked. The change units' collections are read as well as the
   * entity classes, because passkeys are stored without an entity class.
   */
  @Test
  void everyCollectionInTheCoparentDatabaseIsBackedUpUnlessItOnlyHoldsSignInSecrets()
      throws Exception {
    restoreService.ensureCoparentIndexes();
    final Set<String> expected = new TreeSet<>(entityCollections());
    mongoTemplate.getCollectionNames().stream()
        .filter(name -> !name.startsWith("system.") && !name.startsWith("mongock"))
        .forEach(expected::add);
    assertThat(expected).contains(V074CreateCoparentPasskeys.PASSKEYS, "expenses");
    expected.removeAll(
        Set.of(V074CreateCoparentPasskeys.CHALLENGES, V074CreateCoparentPasskeys.UNLOCKS));

    assertThat(collections(BackupService.class, "COPARENT_BACKUP_COLLECTIONS"))
        .containsAll(expected);
    assertThat(collections(RestoreService.class, "COPARENT_IMPORT_ORDER"))
        .containsAll(expected);
  }

  private static Set<String> entityCollections() throws ClassNotFoundException {
    final ClassPathScanningCandidateComponentProvider scanner =
        new ClassPathScanningCandidateComponentProvider(false);
    scanner.addIncludeFilter(new AnnotationTypeFilter(
        org.springframework.data.mongodb.core.mapping.Document.class));
    final Set<String> names = new TreeSet<>();
    for (final BeanDefinition definition
        : scanner.findCandidateComponents("com.simonrowe.coparent")) {
      // Merged, because half the classes name their collection with value and half with collection.
      names.add(AnnotatedElementUtils.getMergedAnnotation(
          Class.forName(definition.getBeanClassName()),
          org.springframework.data.mongodb.core.mapping.Document.class).collection());
    }
    return names;
  }

  @Test
  void backupWritesCoparentRecordsUnderTheirOwnDatabasePath() throws Exception {
    mongoTemplate.getCollection(V043CreateCoparentCollections.FAMILIES)
        .insertOne(new Document("_id", new ObjectId()).append("name", "Example"));

    final Path archive = backupService.createLocalBackup();
    try (ZipFile zip = new ZipFile(archive.toFile())) {
      assertThat(zip.getEntry("databases/coparent/collections/families.json")).isNotNull();
      assertThat(zip.getEntry("collections/families.json")).isNull();
    } finally {
      Files.deleteIfExists(archive);
    }
  }

  @Test
  void restoreReadsCoparentRecordsIntoTheDedicatedDatabase() throws Exception {
    final ObjectId familyId = new ObjectId();
    final Path archive = Files.createTempFile("coparent-restore-", ".zip");
    try (ZipOutputStream output = new ZipOutputStream(Files.newOutputStream(archive))) {
      output.putNextEntry(new ZipEntry("collections/blogs.json"));
      output.write("[]".getBytes(java.nio.charset.StandardCharsets.UTF_8));
      output.closeEntry();
      output.putNextEntry(new ZipEntry("databases/coparent/collections/families.json"));
      output.write("""
          [{"_id":{"$oid":"%s"},"name":"Restored"}]""".formatted(familyId.toHexString())
          .getBytes(java.nio.charset.StandardCharsets.UTF_8));
      output.closeEntry();
    }

    try {
      restoreService.restoreCollections(archive);
      assertThat(mongoTemplate.getCollection(V043CreateCoparentCollections.FAMILIES)
          .countDocuments(new Document("_id", familyId))).isEqualTo(1);
    } finally {
      Files.deleteIfExists(archive);
    }
  }

  @Test
  void restoreRecreatesAllCoparentIndexes() {
    restoreService.ensureCoparentIndexes();

    assertThat(indexNames(V043CreateCoparentCollections.PARENTS))
        .contains("idx_coparent_parent_subject", "idx_coparent_parent_family_subject",
            "idx_coparent_parent_invited_email");
    assertThat(indexNames(V043CreateCoparentCollections.INVITATIONS))
        .contains("idx_coparent_invitation_token");
    assertThat(indexNames(V043CreateCoparentCollections.CONVERSATIONS))
        .contains("idx_coparent_permission_id");
    assertThat(indexNames(AssistantProposalBatch.COLLECTION))
        .contains("idx_coparent_assistant_owner_recent", "idx_coparent_assistant_expiry");
    assertThat(indexNames(V052CreateCoparentExpenses.EXPENSES))
        .contains("idx_coparent_expense_family_date", "idx_coparent_expense_family_agreement",
            "idx_coparent_expense_assistant_action");
    assertThat(indexNames(V054CreateCoparentStatements.TRANSACTIONS))
        .contains("idx_coparent_statement_owner_fingerprint",
            "idx_coparent_statement_owner_status");
    assertThat(indexNames(V054CreateCoparentStatements.UPLOADS))
        .contains("idx_coparent_statement_upload_owner_recent");
    assertThat(indexNames(V055CreateCoparentSettlements.SETTLEMENTS))
        .contains("idx_coparent_settlement_family_recent");
    assertThat(indexNames(V067CreateCoparentSchoolSuggestions.SUGGESTIONS))
        .contains("idx_coparent_school_suggestion_source",
            "idx_coparent_school_suggestion_family_status");
    assertThat(indexNames(V069CreateCoparentDocuments.DOCUMENTS))
        .contains("idx_coparent_document_family_archived_section",
            "idx_coparent_document_family_due");
    assertThat(indexNames(V069CreateCoparentDocuments.OFFERS))
        .contains("idx_coparent_document_offer_source",
            "idx_coparent_document_offer_family_status");
    assertThat(indexNames(V069CreateCoparentDocuments.NOTICES))
        .contains("idx_coparent_document_notice_recipient",
            "idx_coparent_document_notice_send_after");
    assertThat(indexNames(V072CreateCoparentContacts.CONTACTS))
        .contains("idx_coparent_contact_family_archived_kind");
    assertThat(indexNames(V073CreateCoparentViewers.VIEWERS))
        .contains("idx_coparent_viewer_family_email", "idx_coparent_viewer_family_subject",
            "idx_coparent_viewer_subject_status");
    assertThat(indexNames(V074CreateCoparentPasskeys.PASSKEYS))
        .contains("idx_coparent_passkey_credential", "idx_coparent_passkey_subject",
            "idx_coparent_passkey_user_handle");
    assertThat(indexNames(V074CreateCoparentPasskeys.CHALLENGES))
        .contains("idx_coparent_passkey_challenge_expiry");
    assertThat(indexNames(V074CreateCoparentPasskeys.UNLOCKS))
        .contains("idx_coparent_passkey_unlock_expiry");
    assertThat(indexNames(V075CreateCoparentConcerns.CONCERNS))
        .contains("idx_coparent_concern_family_author");
  }

  private List<String> indexNames(final String collection) {
    return mongoTemplate.indexOps(collection).getIndexInfo().stream()
        .map(index -> index.getName())
        .toList();
  }

  @SuppressWarnings("unchecked")
  private static Collection<String> collections(
      final Class<?> type,
      final String fieldName) throws ReflectiveOperationException {
    final Field field = type.getDeclaredField(fieldName);
    field.setAccessible(true);
    return (Collection<String>) field.get(null);
  }
}
