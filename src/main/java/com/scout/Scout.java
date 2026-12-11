package com.scout;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.scout.fetch.GreenhouseFetcher;
import com.scout.fetch.JobFetcher;
import com.scout.fetch.LeverFetcher;
import com.scout.filter.HardFilter;
import com.scout.model.Job;
import com.scout.output.DigestWriter;
import com.scout.output.DigestWriter.Match;
import com.scout.output.StateStore;
import com.scout.output.TelegramNotifier;
import com.scout.score.LlmScorer;

import java.io.IOException;
import java.net.http.HttpClient;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public final class Scout {
    private static final Path CONFIG = Path.of("config", "companies.json");
    private static final Path RESUME = Path.of("data", "resume.txt");
    private static final Path STATE = Path.of("data", "seen_jobs.txt");
    private static final Path DIGEST = Path.of("data", "daily_matches.md");
    private static final String DRY_RUN_BOARD = "cloudflare";

    private record Companies(List<String> greenhouse, List<String> lever) {
    }

    private record Board(String provider, String token, JobFetcher fetcher) {
    }

    private Scout() {
    }

    public static void main(String[] args) throws IOException, InterruptedException {
        try (var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build()) {
            var json = new ObjectMapper();
            var greenhouse = new GreenhouseFetcher(client, json);
            var filter = new HardFilter();
            if (args.length == 1 && "--dry-run".equals(args[0])) {
                var jobs = greenhouse.fetch(DRY_RUN_BOARD);
                long count = jobs.stream().filter(filter::matches).count();
                System.out.printf("Dry run (Greenhouse / %s): %d fetched, %d passed the hard filter.%n",
                        DRY_RUN_BOARD, jobs.size(), count);
                return;
            }
            if (args.length != 0) {
                throw new IllegalArgumentException("Usage: Scout [--dry-run]");
            }
            run(client, json, greenhouse, filter);
        }
    }

    private static void run(HttpClient client, ObjectMapper json, GreenhouseFetcher greenhouse, HardFilter filter)
            throws IOException, InterruptedException {
        var scorer = new LlmScorer(client, json, System.getenv("GEMINI_API_KEY"),
                System.getenv().getOrDefault("GEMINI_MODEL", LlmScorer.DEFAULT_MODEL), readResume());
        Companies companies = json.readValue(CONFIG.toFile(), Companies.class);
        List<Board> boards = new ArrayList<>();
        var lever = new LeverFetcher(client, json);
        companies.greenhouse().forEach(token -> boards.add(new Board("Greenhouse", token, greenhouse)));
        companies.lever().forEach(token -> boards.add(new Board("Lever", token, lever)));
        List<Job> jobs = fetch(boards);

        var state = new StateStore(STATE);
        Set<String> seen = state.load();
        List<Match> scored = new ArrayList<>();
        IOException scoringFailure = null;
        for (Job job : jobs) {
            if (seen.contains(job.id()) || !filter.matches(job)) {
                continue;
            }
            try {
                scored.add(new Match(job, scorer.score(job)));
                seen.add(job.id());
            } catch (IOException error) {
                scoringFailure = new IOException("Scoring stopped at " + job.id() + ": " + error.getMessage());
                break;
            }
        }
        if (scoringFailure != null && scored.isEmpty()) {
            throw scoringFailure;
        }

        var writer = new DigestWriter();
        LocalDate date = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        var matches = writer.write(DIGEST, date, scored);
        if (!scored.isEmpty() || Files.notExists(STATE)) {
            state.save(seen);
        }
        System.out.printf("Fetched %d postings, scored %d new jobs, wrote %d matches to %s.%n",
                jobs.size(), scored.size(), matches.size(), DIGEST);
        if (!matches.isEmpty()) {
            new TelegramNotifier(client, json).notify(DIGEST, System.getenv("TELEGRAM_BOT_TOKEN"),
                    System.getenv("TELEGRAM_CHAT_ID"));
        }
        if (scoringFailure != null) {
            throw scoringFailure;
        }
    }

    private static List<Job> fetch(List<Board> boards) throws IOException, InterruptedException {
        List<Job> jobs = new ArrayList<>();
        int available = 0;
        for (Board board : boards) {
            try {
                jobs.addAll(board.fetcher().fetch(board.token()));
                available++;
            } catch (IOException error) {
                System.err.printf("Skipping %s board %s (%s).%n", board.provider(), board.token(), error.getMessage());
            }
        }
        if (available == 0) {
            throw new IOException("No configured job boards were available.");
        }
        return jobs;
    }

    private static String readResume() throws IOException {
        String content = System.getenv("SCOUT_RESUME_TEXT");
        if (content == null || content.isBlank()) {
            if (!Files.isRegularFile(RESUME)) {
                throw new IOException("Provide data/resume.txt or set SCOUT_RESUME_TEXT.");
            }
            content = Files.readString(RESUME);
        }
        if (content.isBlank()) {
            throw new IOException("The resume text is empty.");
        }
        return content;
    }
}
