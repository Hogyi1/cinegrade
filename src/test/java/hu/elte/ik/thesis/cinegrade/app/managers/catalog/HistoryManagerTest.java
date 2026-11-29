package hu.elte.ik.thesis.cinegrade.app.managers.catalog;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("HistoryManager Unit Tests")
class HistoryManagerTest {

    private HistoryManager historyManager;
    private AtomicInteger value;

    @BeforeEach
    void setUp() {
        historyManager = new HistoryManager();
        value = new AtomicInteger(0);
    }

    @Test
    @DisplayName("Record, undo and redo restore state in reverse and forward order")
    void testRecordUndoRedo() {
        value.set(10);
        historyManager.record(new HistoryManager.HistoryEntry(
                "Exposure +1", Set.of("photo-1"),
                () -> value.set(0),
                () -> value.set(10)));

        value.set(25);
        historyManager.record(new HistoryManager.HistoryEntry(
                "Exposure +2.5", Set.of("photo-1"),
                () -> value.set(10),
                () -> value.set(25)));

        historyManager.undo();
        assertEquals(10, value.get());

        historyManager.undo();
        assertEquals(0, value.get());

        historyManager.redo();
        assertEquals(10, value.get());

        historyManager.redo();
        assertEquals(25, value.get());
    }

    @Test
    @DisplayName("Recording a new step clears the redo stack")
    void testNewRecordClearsRedoStack() {
        value.set(1);
        historyManager.record(new HistoryManager.HistoryEntry(
                "Step 1", Set.of("p1"), () -> value.set(0), () -> value.set(1)));

        historyManager.undo();
        assertEquals(0, value.get());

        value.set(2);
        historyManager.record(new HistoryManager.HistoryEntry(
                "Branch Step", Set.of("p1"), () -> value.set(0), () -> value.set(2)));

        historyManager.redo();
        assertEquals(2, value.get(), "Redo stack must be empty after a new action");
    }

    @Test
    @DisplayName("Record calls triggered during undo or redo replay are ignored")
    void testReplayGuardsAgainstRecursiveRecord() {
        AtomicInteger replayCount = new AtomicInteger(0);

        historyManager.record(new HistoryManager.HistoryEntry(
                "Self-recording change", Set.of("p1"),
                () -> {
                    replayCount.incrementAndGet();
                    historyManager.record(new HistoryManager.HistoryEntry(
                            "Nested", Set.of("p1"), () -> {}, () -> {}));
                },
                () -> {}));

        historyManager.undo();
        assertEquals(1, replayCount.get());

        historyManager.undo();
        assertEquals(1, replayCount.get(), "Nested record during replay must not enter undo stack");
    }

    @Test
    @DisplayName("forgetPhoto removes only steps referencing the removed photo")
    void testForgetPhotoFiltersEntries() {
        List<String> executed = new ArrayList<>();

        historyManager.record(new HistoryManager.HistoryEntry(
                "Keep photo A", Set.of("photo-A"),
                () -> executed.add("undo-A"), () -> {}));
        historyManager.record(new HistoryManager.HistoryEntry(
                "Remove photo B", Set.of("photo-B"),
                () -> executed.add("undo-B"), () -> {}));

        historyManager.forgetPhoto("photo-B");
        historyManager.undo();
        historyManager.undo();

        assertEquals(List.of("undo-A"), executed);
    }

    @Test
    @DisplayName("Undo stack enforces maximum capacity of 100 entries")
    void testMaxCapacityLimit() {
        AtomicInteger undoCalls = new AtomicInteger(0);

        for (int i = 0; i < 120; i++) {
            historyManager.record(new HistoryManager.HistoryEntry(
                    "Step " + i, Set.of("p1"), undoCalls::incrementAndGet, () -> {}));
        }

        for (int i = 0; i < 120; i++) {
            historyManager.undo();
        }

        assertEquals(100, undoCalls.get(), "History stack must retain at most 100 entries");
    }

    @Test
    @DisplayName("Registered listener receives undo and redo notifications")
    void testListenerNotifications() {
        List<String> messages = new ArrayList<>();
        historyManager.registerListener((text, isUndo) -> messages.add(text));

        historyManager.undo();
        historyManager.record(new HistoryManager.HistoryEntry(
                "Contrast", Set.of("p1"), () -> {}, () -> {}));
        historyManager.undo();
        historyManager.redo();

        assertEquals(List.of("Nothing to undo", "Contrast", "Undo: Contrast", "Redo: Contrast"), messages);
    }
}
