package com.scout.output;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StateStoreTest {
    @TempDir
    Path directory;

    @Test
    void missingStateFileStartsEmptyWithoutCreatingIt() throws Exception {
        Path file = directory.resolve("seen_jobs.txt");
        assertTrue(new StateStore(file).load().isEmpty());
        assertFalse(Files.exists(file));
    }

    @Test
    void deduplicatesPersistedIdsAndKeepsBoardNamespaces() throws Exception {
        Path file = directory.resolve("seen_jobs.txt");
        Files.writeString(file, " greenhouse:stripe:10 \n\ngreenhouse:stripe:10\n");
        var store = new StateStore(file);
        var seen = store.load();
        assertFalse(seen.add("greenhouse:stripe:10"));
        assertTrue(seen.add("greenhouse:cloudflare:10"));
        assertTrue(seen.add("lever:example:10"));
        store.save(seen);

        assertEquals(Set.of("greenhouse:stripe:10", "greenhouse:cloudflare:10", "lever:example:10"),
                new StateStore(file).load());
        assertEquals("greenhouse:cloudflare:10\ngreenhouse:stripe:10\nlever:example:10\n", Files.readString(file));
    }
}
