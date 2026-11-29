package hu.elte.ik.thesis.cinegrade.domain.objects;

import hu.elte.ik.thesis.cinegrade.domain.enums.ImportMethod;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("PhotoEntry Domain Object Unit Tests")
class PhotoEntryTest {

    @Test
    @DisplayName("PhotoEntry initialization on import sets default flags and UUID")
    void testInitializationOnImport() {
        File dummyFile = new File("non_existent_test_image.cr3");
        PhotoEntry entry = new PhotoEntry(dummyFile);

        assertNotNull(entry.getId());
        assertFalse(entry.getId().isBlank());
        assertNotNull(entry.getDateImported());
        assertFalse(entry.getIsEdited().get());
        assertFalse(entry.getIsLiked().get());
        assertFalse(entry.isMissingPhoto());
        assertEquals(0, entry.getRating());
    }

    @Test
    @DisplayName("PhotoEntry state mutations update observable JavaFX properties")
    void testStateMutations() {
        PhotoEntry entry = new PhotoEntry(new File("test.jpg"));

        entry.getIsEdited().set(true);
        entry.getIsLiked().set(true);
        entry.setRating(5);
        entry.setColorLabel("Blue");
        entry.setComment("Best shot");

        assertTrue(entry.getIsEdited().get());
        assertTrue(entry.getIsLiked().get());
        assertEquals(5, entry.getRatingProperty().get());
        assertEquals("Blue", entry.getColorLabelProperty().get());
        assertTrue(entry.hasComment());
        assertEquals("Best shot", entry.getComment());
    }

    @Test
    @DisplayName("DAO constructor flags missing photo when file does not exist and clears it when it does")
    void testDaoReconstructionAndMissingDetection(@TempDir Path tempDir) throws IOException {
        Path existingPath = Files.writeString(tempDir.resolve("sample.arw"), "raw");
        Path missingPath = tempDir.resolve("deleted.arw");
        Instant importedAt = Instant.now();

        PhotoEntry existing = new PhotoEntry(
                "id-1", "batch-1", existingPath.toFile(), 2048000L, 4, "Red",
                importedAt, ImportMethod.COPY, "D:/photos/sample.arw",
                "image/x-sony-arw", true, 90,
                true, true, "Sample comment"
        );
        PhotoEntry missing = new PhotoEntry(
                "id-2", "batch-1", missingPath.toFile(), 1024L, 0, null,
                importedAt, ImportMethod.ADD, missingPath.toString(),
                "image/x-sony-arw", true, 0,
                false, false, null
        );

        assertFalse(existing.isMissingPhoto());
        assertTrue(missing.isMissingPhoto());
        assertEquals("id-1", existing.getId());
        assertEquals(4, existing.getRating());
        assertEquals("Red", existing.getColorLabel());
        assertTrue(existing.getIsLiked().get());
        assertTrue(existing.getIsEdited().get());
        assertTrue(existing.isRaw());
    }

    @Test
    @DisplayName("getDatabaseFilePath stores relative path for COPY inside catalog and absolute path for ADD")
    void testDatabaseFilePathResolution(@TempDir Path catalogDir) {
        Path insideCatalog = catalogDir.resolve("media").resolve("Import_1").resolve("pic.cr2");

        PhotoEntry copied = new PhotoEntry(insideCatalog.toFile());
        copied.setImportMethod(ImportMethod.COPY);
        assertEquals("media/Import_1/pic.cr2", copied.getDatabaseFilePath(catalogDir));

        PhotoEntry added = new PhotoEntry(insideCatalog.toFile());
        added.setImportMethod(ImportMethod.ADD);
        String expectedAbsolute = insideCatalog.toFile().getAbsolutePath().replace('\\', '/');
        assertEquals(expectedAbsolute, added.getDatabaseFilePath(catalogDir));
    }
}
