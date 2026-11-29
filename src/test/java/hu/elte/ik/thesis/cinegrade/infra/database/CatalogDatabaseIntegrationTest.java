package hu.elte.ik.thesis.cinegrade.infra.database;

import hu.elte.ik.thesis.cinegrade.domain.enums.ImportMethod;
import hu.elte.ik.thesis.cinegrade.domain.enums.WhiteBalanceType;
import hu.elte.ik.thesis.cinegrade.domain.objects.EditState;
import hu.elte.ik.thesis.cinegrade.domain.objects.PhotoEntry;
import hu.elte.ik.thesis.cinegrade.infra.database.dao.catalog.EditStateDao;
import hu.elte.ik.thesis.cinegrade.infra.database.dao.catalog.PhotoDao;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.CompletionException;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Catalog SQLite Database Integration Tests")
class CatalogDatabaseIntegrationTest {

    @Test
    @DisplayName("PhotoDao and EditStateDao persist, update and cascade delete inside TransactionRunner")
    void testPhotoAndEditStateLifecycleWithCascade(@TempDir Path tempDir) throws IOException {
        Path dbFile = tempDir.resolve("test_catalog.cgproj");
        Path photoFile = Files.writeString(tempDir.resolve("IMG_0001.CR2"), "raw-bytes");

        try (CatalogDatabase db = new CatalogDatabase(dbFile);
             TransactionRunner tx = new TransactionRunner(db.getConnection(), "test-catalog")) {

            PhotoDao photoDao = new PhotoDao(db.getConnection(), tempDir);
            EditStateDao editStateDao = new EditStateDao(db.getConnection());

            PhotoEntry entry = new PhotoEntry(photoFile.toFile());
            entry.setImportId("import-1");
            entry.setImportMethod(ImportMethod.COPY);
            entry.setOriginalPath(photoFile.toAbsolutePath().toString());
            entry.setMimeType("image/x-canon-cr2");
            entry.setRaw(true);

            EditState state = new EditState(entry.getId());
            state.setExposure(1.75f);
            state.setContrast(30.0f);
            state.applyWhiteBalance(WhiteBalanceType.DAYLIGHT);
            state.getHsl()[0] = 12.5f;

            tx.execute(c -> {
                photoDao.insert(entry);
                editStateDao.upsert(state);
            }).join();

            tx.execute(c -> {
                photoDao.updateRating(entry.getId(), 5);
                photoDao.updateComment(entry.getId(), "Golden hour");
            }).join();

            Optional<PhotoEntry> loadedPhoto = tx.read(c -> photoDao.findById(entry.getId())).join();
            Optional<EditState> loadedEdit = tx.read(c -> editStateDao.findByPhotoId(entry.getId())).join();

            assertTrue(loadedPhoto.isPresent());
            assertEquals(5, loadedPhoto.get().getRating());
            assertEquals("Golden hour", loadedPhoto.get().getComment());
            assertFalse(loadedPhoto.get().isMissingPhoto());

            assertTrue(loadedEdit.isPresent());
            assertEquals(1.75f, loadedEdit.get().getExposure(), 1e-5f);
            assertEquals(30.0f, loadedEdit.get().getContrast(), 1e-5f);
            assertEquals(WhiteBalanceType.DAYLIGHT, loadedEdit.get().getWhiteBalance());
            assertEquals(12.5f, loadedEdit.get().getHsl()[0], 1e-5f);

            tx.execute(c -> photoDao.delete(entry.getId())).join();

            assertTrue(tx.read(c -> photoDao.findById(entry.getId())).join().isEmpty());
            assertTrue(tx.read(c -> editStateDao.findByPhotoId(entry.getId())).join().isEmpty(),
                    "Deleting photo must cascade delete its edit_states row");
        }
    }

    @Test
    @DisplayName("TransactionRunner rolls back all writes when an exception occurs mid-transaction")
    void testTransactionRollbackOnFailure(@TempDir Path tempDir) throws IOException {
        Path dbFile = tempDir.resolve("rollback_test.cgproj");
        Path photoFile = Files.writeString(tempDir.resolve("IMG_0002.JPG"), "jpg-bytes");

        try (CatalogDatabase db = new CatalogDatabase(dbFile);
             TransactionRunner tx = new TransactionRunner(db.getConnection(), "test-rollback")) {

            PhotoDao photoDao = new PhotoDao(db.getConnection(), tempDir);

            PhotoEntry entry = new PhotoEntry(photoFile.toFile());
            entry.setImportId("import-rollback");
            entry.setImportMethod(ImportMethod.ADD);
            entry.setOriginalPath(photoFile.toAbsolutePath().toString());

            assertThrows(CompletionException.class, () -> tx.execute(c -> {
                photoDao.insert(entry);
                throw new RuntimeException("Simulated crash before commit");
            }).join());

            assertTrue(tx.read(c -> photoDao.findAll()).join().isEmpty(),
                    "Failed transaction must roll back earlier inserts");
        }
    }
}
