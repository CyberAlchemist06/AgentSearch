package com.scout;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.scout.fetch.AmazonFetcher;
import com.scout.fetch.AshbyFetcher;
import com.scout.fetch.GoogleFetcher;
import com.scout.fetch.GreenhouseFetcher;
import com.scout.fetch.JobFetcher;
import com.scout.fetch.LeverFetcher;
import com.scout.fetch.MicrosoftFetcher;
import com.scout.fetch.SalesforceFetcher;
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
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class Scout {
    private static final Path CONFIG = Path.of("config", "companies.json");
    private static final Path RESUME = Path.of("data", "resume.txt");
    private static final Path STATE = Path.of("data", "seen_jobs.txt");
    private static final Path DIGEST = Path.of("data", "daily_matches.md");
    private static final Path ROLLING_DIGEST = Path.of("data", "last_24_hours_matches.md");
    private static final String DRY_RUN_BOARD = "cloudflare";
    private static final int MAX_CONSECUTIVE_UNAVAILABLE_COMPANIES = 3;

    private record Companies(List<String> greenhouse, List<String> lever, List<String> ashby,
                             List<String> careerSites) {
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
            if (args.length >= 1 && args.length <= 2 && "--dry-run".equals(args[0])) {
                Board board = args.length == 1 ? new Board("Greenhouse", DRY_RUN_BOARD, greenhouse)
                        : configuredBoards(client, json, greenhouse).stream()
                                .filter(configured -> configured.token().equalsIgnoreCase(args[1]))
                                .findFirst()
                                .orElseThrow(() -> new IllegalArgumentException("Unknown board: " + args[1]));
                dryRun(board, filter, args.length == 2);
                return;
            }
            if (args.length != 0) {
                throw new IllegalArgumentException("Usage: Scout [--dry-run [company]]");
            }
            run(client, json, greenhouse, filter);
        }
    }

    private static void dryRun(Board board, HardFilter filter, boolean verifyDetails)
            throws IOException, InterruptedException {
        var jobs = board.fetcher().fetch(board.token()).stream()
                .collect(java.util.stream.Collectors.toMap(Job::id, job -> job, (first, duplicate) -> first,
                        LinkedHashMap::new));
        var eligible = jobs.values().stream().filter(filter::matches).toList();
        System.out.printf("Dry run (%s / %s): %d fetched, %d passed the hard filter.%n",
                board.provider(), board.token(), jobs.size(), eligible.size());
        if (verifyDetails && !eligible.isEmpty()) {
            Job sample = board.fetcher().enrich(eligible.getFirst());
            if (sample.description().isBlank()) {
                throw new IOException("The sample job has no description.");
            }
            System.out.printf("Verified job description for %s (%s).%n", sample.title(), sample.location());
            System.out.println(sample.url());
        }
    }

    private static void run(HttpClient client, ObjectMapper json, GreenhouseFetcher greenhouse, HardFilter filter)
            throws IOException, InterruptedException {
        var writer = new DigestWriter();
        if (Files.exists(ROLLING_DIGEST)) {
            writer.writeRolling(ROLLING_DIGEST, Instant.now(), List.of());
        }
        var scorer = new LlmScorer(client, json, System.getenv("GEMINI_API_KEY"),
                System.getenv().getOrDefault("GEMINI_MODEL", LlmScorer.DEFAULT_MODEL), readResume());
        Map<String, Posting> jobs = fetch(configuredBoards(client, json, greenhouse));

        var state = new StateStore(STATE);
        Set<String> seen = state.load();
        List<Match> scored = new ArrayList<>();
        Set<String> deferredCompanies = new HashSet<>();
        IOException scoringFailure = null;
        int consecutiveUnavailableCompanies = 0;
        for (Posting posting : jobs.values()) {
            Job job = posting.job();
            if (seen.contains(job.id()) || !filter.matches(job)) {
                continue;
            }
            String company = job.company().strip().toLowerCase(Locale.ROOT);
            if (deferredCompanies.contains(company)) {
                continue;
            }
            try {
                job = posting.fetcher().enrich(job);
            } catch (IOException error) {
                System.err.printf("Skipping posting %s (%s).%n", job.id(), error.getMessage());
                continue;
            }
            if (!filter.matches(job)) {
                continue;
            }
            try {
                scored.add(new Match(job, scorer.score(job)));
                seen.add(job.id());
                consecutiveUnavailableCompanies = 0;
            } catch (LlmScorer.ServiceUnavailableException error) {
                deferredCompanies.add(company);
                System.err.printf("Deferring %s after %s on posting %s.%n",
                        job.company(), error.getMessage(), job.id());
                if (++consecutiveUnavailableCompanies >= MAX_CONSECUTIVE_UNAVAILABLE_COMPANIES) {
                    scoringFailure = new IOException("Gemini server errors persisted for three companies", error);
                    break;
                }
            } catch (IOException error) {
                scoringFailure = new IOException("Scoring stopped at " + job.id() + ": " + error.getMessage(), error);
                break;
            }
        }
        if (!deferredCompanies.isEmpty()) {
            System.err.printf("Deferred scoring for %d companies until a later run.%n", deferredCompanies.size());
        }
        if (scoringFailure != null && scored.isEmpty()) {
            throw scoringFailure;
        }

        Instant now = Instant.now();
        LocalDate date = LocalDate.ofInstant(now, ZoneId.of("Asia/Kolkata"));
        var matches = writer.write(DIGEST, date, scored);
        writer.writeRolling(ROLLING_DIGEST, now, matches);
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

    private record Posting(Job job, JobFetcher fetcher) {
    }

    private static List<Board> configuredBoards(HttpClient client, ObjectMapper json, GreenhouseFetcher greenhouse)
            throws IOException {
        Companies companies = json.readValue(CONFIG.toFile(), Companies.class);
        var lever = new LeverFetcher(client, json);
        var ashby = new AshbyFetcher(client, json);
        Map<String, JobFetcher> careerSites = Map.of("google", new GoogleFetcher(client, json),
                "microsoft", new MicrosoftFetcher(client, json), "salesforce", new SalesforceFetcher(client, json),
                "amazon", new AmazonFetcher(client, json));
        List<Board> boards = new ArrayList<>();
        companies.greenhouse().forEach(token -> boards.add(new Board("Greenhouse", token, greenhouse)));
        companies.lever().forEach(token -> boards.add(new Board("Lever", token, lever)));
        if (companies.ashby() != null) {
            companies.ashby().forEach(token -> boards.add(new Board("Ashby", token, ashby)));
        }
        if (companies.careerSites() != null) {
            for (String token : companies.careerSites()) {
                JobFetcher fetcher = careerSites.get(token);
                if (fetcher == null) {
                    throw new IOException("Unsupported career site: " + token);
                }
                boards.add(new Board("Careers", token, fetcher));
            }
        }
        return boards;
    }

    private static Map<String, Posting> fetch(List<Board> boards) throws IOException, InterruptedException {
        Map<String, Posting> jobs = new LinkedHashMap<>();
        int available = 0;
        for (Board board : boards) {
            try {
                for (Job job : board.fetcher().fetch(board.token())) {
                    jobs.putIfAbsent(job.id(), new Posting(job, board.fetcher()));
                }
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
