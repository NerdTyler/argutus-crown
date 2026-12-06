package com.argutus.crown.store;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** 1.2.1 (MED-8): saves go through a temp file + atomic rename. */
class CrownStoreAtomicTest {

    @Test void saveLeavesNoTempFileAndRoundTrips(@TempDir Path dir) throws Exception {
        CrownStore store = new CrownStore(dir.toFile());
        CrownData d = new CrownData();
        d.catchUpDone = true;
        d.lastDailyDate = "2026-11-28";
        store.save(d);
        File live = new File(dir.toFile(), "crown.yml");
        assertTrue(live.exists());
        assertFalse(new File(dir.toFile(), "crown.yml.tmp").exists(), "temp file must be renamed away");
        CrownData back = store.load();
        assertTrue(back.catchUpDone);
        assertEquals("2026-11-28", back.lastDailyDate);
    }

    @Test void secondSaveReplacesFirstAtomically(@TempDir Path dir) throws Exception {
        CrownStore store = new CrownStore(dir.toFile());
        CrownData d = new CrownData();
        d.claimSeq = 1;
        store.save(d);
        d.claimSeq = 2;
        store.save(d);
        assertEquals(2, store.load().claimSeq);
        try (var stream = Files.list(dir)) {
            assertEquals(1, stream.count(), "only the live file may remain");
        }
    }
}
