package com.scout.output;

import com.scout.model.Job;
import com.scout.output.DigestWriter.Match;
import com.scout.score.Score;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DigestWriterTest {
    @TempDir
    Path directory;

    @Test
    void writesInclusiveThresholdAndSortsHighestFirst() throws Exception {
        Path file = directory.resolve("daily_matches.md");
        var threshold = match("Boundary", 75);
        var high = match("Top match", 94);
        var low = match("Below threshold", 74);

        assertEquals(List.of(high, threshold), new DigestWriter().write(
                file, LocalDate.of(2026, 12, 11), List.of(threshold, low, high)));
        String digest = Files.readString(file);
        assertTrue(digest.startsWith("# Daily job matches — 2026-12-11"));
        assertTrue(digest.indexOf("94/100") < digest.indexOf("75/100"));
        assertTrue(digest.contains("[Apply](<https://example.com/apply>)"));
        assertTrue(digest.contains("**Matched signals** — Kafka"));
        assertTrue(digest.contains("**Gaps** — Cassandra"));
        assertFalse(digest.contains("Below threshold"));
    }

    @Test
    void writesAnEmptyDigestWhenNothingQualifies() throws Exception {
        Path file = directory.resolve("daily_matches.md");
        assertTrue(new DigestWriter().write(file, LocalDate.of(2026, 12, 11), List.of()).isEmpty());
        assertTrue(Files.readString(file).contains("No newly scored roles reached 75/100."));
    }

    @Test
    void preservesMatchesAcrossRunsOnTheSameIndiaDate() throws Exception {
        Path file = directory.resolve("daily_matches.md");
        var writer = new DigestWriter();
        LocalDate date = LocalDate.of(2026, 12, 11);
        writer.write(file, date, List.of(match("First match", 76)));
        writer.write(file, date, List.of(match("Second match", 95)));
        String digest = Files.readString(file);
        assertTrue(digest.indexOf("95/100") < digest.indexOf("76/100"));
        assertTrue(digest.contains("First match"));
        assertTrue(writer.write(file, date, List.of()).isEmpty());
        assertEquals(digest, Files.readString(file));

        writer.write(file, date.plusDays(1), List.of());
        assertFalse(Files.readString(file).contains("First match"));
    }

    @Test
    void rollingBackupKeepsMatchesAcrossMidnightAndExpiresThemAfter24Hours() throws Exception {
        Path file = directory.resolve("last_24_hours_matches.md");
        var writer = new DigestWriter();
        Instant first = Instant.parse("2026-12-14T17:00:00Z");
        var earlier = match("Earlier match", 76, "earlier");
        var later = match("Later match", 95, "later");

        writer.writeRolling(file, first, List.of(earlier));
        writer.writeRolling(file, first.plusSeconds(7200), List.of(earlier, later));
        String backup = Files.readString(file);
        assertTrue(backup.indexOf("Later match") < backup.indexOf("Earlier match"));
        assertEquals(1, backup.lines().filter(line -> line.contains("Earlier match")).count());

        writer.writeRolling(file, first.plusSeconds(86400), List.of());
        backup = Files.readString(file);
        assertFalse(backup.contains("Earlier match"));
        assertTrue(backup.contains("Later match"));

        writer.writeRolling(file, first.plusSeconds(93600), List.of());
        assertTrue(Files.readString(file).contains("No qualifying matches"));
    }

    private static Match match(String title, int score) {
        return match(title, score, "apply");
    }

    private static Match match(String title, int score, String path) {
        var job = new Job(title, "Example", title, "Pune", "", URI.create("https://example.com/" + path));
        return new Match(job, new Score(score, "Staff IC", List.of("Kafka"), List.of("Cassandra"),
                "Highlight event-driven design.", "Apply."));
    }
}
