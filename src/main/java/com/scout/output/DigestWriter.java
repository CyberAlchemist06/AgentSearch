package com.scout.output;

import com.scout.model.Job;
import com.scout.score.Score;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public final class DigestWriter {
    public static final int MIN_SCORE = 75;
    private static final Pattern SECTION_TITLE = Pattern.compile("^## .* — ([0-9]{1,3})/100$");

    public record Match(Job job, Score score) {
    }

    private record Section(int score, String markdown) {
    }

    public List<Match> write(Path path, LocalDate date, List<Match> scored) throws IOException {
        List<Match> matches = scored.stream()
                .filter(match -> match.score().matchScore() >= MIN_SCORE)
                .sorted(Comparator.comparingInt((Match match) -> match.score().matchScore()).reversed()
                        .thenComparing(match -> match.job().id()))
                .toList();
        String heading = "# Daily job matches — " + date + "\n\n";
        List<Section> sections = readSections(path, heading);
        matches.stream().map(DigestWriter::render).forEach(sections::add);
        sections.sort(Comparator.comparingInt(Section::score).reversed());
        var markdown = new StringBuilder(heading);
        if (sections.isEmpty()) {
            markdown.append("No newly scored roles reached ").append(MIN_SCORE).append("/100.\n");
        }
        sections.forEach(section -> markdown.append(section.markdown()).append("\n\n"));
        AtomicText.write(path, markdown.toString());
        return matches;
    }

    private static List<Section> readSections(Path path, String heading) throws IOException {
        List<Section> sections = new ArrayList<>();
        if (Files.notExists(path)) {
            return sections;
        }
        String existing = Files.readString(path).replace("\r\n", "\n");
        if (!existing.startsWith(heading)) {
            return sections;
        }
        for (String section : existing.substring(heading.length()).split("\\n(?=## )")) {
            String title = section.lines().findFirst().orElse("");
            var matcher = SECTION_TITLE.matcher(title);
            if (matcher.matches()) {
                sections.add(new Section(Integer.parseInt(matcher.group(1)), section.stripTrailing()));
            }
        }
        return sections;
    }

    private static Section render(Match match) {
        Job job = match.job();
        Score score = match.score();
        String markdown = new StringBuilder("## ").append(escape(job.title())).append(" — ").append(score.matchScore())
                    .append("/100\n\n")
                    .append(escape(job.company())).append(" · ").append(escape(job.location())).append("\n\n")
                    .append("[Apply](<").append(job.url().toASCIIString()).append(">)\n\n")
                    .append("- **Seniority fit** — ").append(escape(score.seniorityFit())).append('\n')
                    .append("- **Matched signals** — ").append(signals(score.matchedSignals())).append('\n')
                    .append("- **Gaps** — ").append(signals(score.missingGaps())).append('\n')
                    .append("- **Resume tweak** — ").append(escape(score.resumeTweak())).append('\n')
                    .append("- **Recommendation** — ").append(escape(score.recommendation())).toString();
        return new Section(score.matchScore(), markdown);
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
