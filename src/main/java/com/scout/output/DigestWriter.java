package com.scout.output;

import com.scout.model.Job;
import com.scout.score.Score;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

public final class DigestWriter {
    public static final int MIN_SCORE = 75;

    public record Match(Job job, Score score) {
    }

    public List<Match> write(Path path, LocalDate date, List<Match> scored) throws IOException {
        List<Match> matches = scored.stream()
                .filter(match -> match.score().matchScore() >= MIN_SCORE)
                .sorted(Comparator.comparingInt((Match match) -> match.score().matchScore()).reversed()
                        .thenComparing(match -> match.job().id()))
                .toList();
        var markdown = new StringBuilder("# Daily job matches — ").append(date).append("\n\n");
        if (matches.isEmpty()) {
            markdown.append("No newly scored roles reached ").append(MIN_SCORE).append("/100.\n");
        }
        for (Match match : matches) {
            Job job = match.job();
            Score score = match.score();
            markdown.append("## ").append(escape(job.title())).append(" — ").append(score.matchScore())
                    .append("/100\n\n")
                    .append(escape(job.company())).append(" · ").append(escape(job.location())).append("\n\n")
                    .append("[Apply](<").append(job.url().toASCIIString()).append(">)\n\n")
                    .append("- **Seniority fit** — ").append(escape(score.seniorityFit())).append('\n')
                    .append("- **Matched signals** — ").append(signals(score.matchedSignals())).append('\n')
                    .append("- **Gaps** — ").append(signals(score.missingGaps())).append('\n')
                    .append("- **Resume tweak** — ").append(escape(score.resumeTweak())).append('\n')
                    .append("- **Recommendation** — ").append(escape(score.recommendation())).append("\n\n");
        }
        AtomicText.write(path, markdown.toString());
        return matches;
    }

    private static String signals(List<String> signals) {
        return signals.isEmpty() ? "None identified" : signals.stream().map(DigestWriter::escape)
                .collect(Collectors.joining("; "));
    }

    private static String escape(String value) {
        return value.replaceAll("\\s+", " ").strip()
                .replaceAll("([\\\\`*_{}\\[\\]()<>#!~|&])", "\\\\$1");
    }
}
