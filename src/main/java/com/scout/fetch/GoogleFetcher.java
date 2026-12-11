package com.scout.fetch;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.scout.model.Job;
import org.jsoup.Jsoup;

import java.io.IOException;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;
import java.util.regex.Pattern;

public final class GoogleFetcher implements JobFetcher {
    private static final String RESULTS = "https://www.google.com/about/careers/applications/jobs/results/";
    private static final Pattern JOB_DATA =
            Pattern.compile("\\bkey:\\s*'ds:1'.*?\\bdata:\\s*(\\[.*])\\s*,\\s*sideChannel:", Pattern.DOTALL);
    private static final List<String> SEARCHES = List.of(
            "senior software engineer", "staff software engineer", "principal engineer",
            "solutions architect", "technical lead");
    private final HttpClient client;
    private final ObjectMapper json;

    public GoogleFetcher(HttpClient client, ObjectMapper json) {
        this.client = client;
        this.json = json;
    }

    @Override
    public List<Job> fetch(String boardToken) throws IOException, InterruptedException {
        List<Job> jobs = new ArrayList<>();
        for (String keyword : SEARCHES) {
            // Google Careers' robots.txt disallows paginated results.
            String url = RESULTS + "?location=India&q=" + URLEncoder.encode(keyword, StandardCharsets.UTF_8);
            jobs.addAll(parse(BoardJson.get(client, url)));
        }
        return jobs;
    }

    List<Job> parse(String html) throws IOException {
        for (var script : Jsoup.parse(html).select("script")) {
            var matcher = JOB_DATA.matcher(script.data());
            if (matcher.find()) {
                return parseJobs(json.readTree(matcher.group(1)));
            }
        }
        throw new IOException("Google Careers search payload was unavailable");
    }

    private List<Job> parseJobs(JsonNode data) throws IOException {
        JsonNode postings = data.path(0);
        if (postings.isNull() && data.path(2).asInt(-1) == 0) {
            return List.of();
        }
        if (!postings.isArray()) {
            throw new IOException("Google Careers job array was unavailable");
        }
        List<Job> jobs = new ArrayList<>();
        for (JsonNode posting : postings) {
            String id = posting.path(0).asText("");
            if (!id.matches("[0-9]+") || !posting.path(1).isTextual() || !posting.path(9).isArray()) {
                throw new IOException("Google Careers job fields changed");
            }
            StringJoiner locations = new StringJoiner(" / ");
            posting.path(9).forEach(location -> locations.add(location.path(0).asText("")));
            String description = BoardJson.plainText(posting.path(10).path(1).asText("") + " "
                    + posting.path(3).path(1).asText("") + " " + posting.path(4).path(1).asText(""));
            if (description.isBlank()) {
                throw new IOException("Google Careers job description was unavailable");
            }
            jobs.add(BoardJson.job("careers", "google", id, posting.path(1).asText(),
                    locations.toString(), description, RESULTS + id));
        }
        return jobs;
    }
}
