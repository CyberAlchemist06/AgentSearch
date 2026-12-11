package com.scout.fetch;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.scout.model.Job;

import java.io.IOException;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;

import static com.scout.fetch.BoardJson.text;

public final class MicrosoftFetcher implements JobFetcher {
    private static final String ORIGIN = "https://apply.careers.microsoft.com";
    private static final String API = ORIGIN + "/api/pcsx/";
    private final HttpClient client;
    private final ObjectMapper json;

    public MicrosoftFetcher(HttpClient client, ObjectMapper json) {
        this.client = client;
        this.json = json;
    }

    @Override
    public List<Job> fetch(String boardToken) throws IOException, InterruptedException {
        List<Job> jobs = new ArrayList<>();
        for (String keyword : List.of("software engineer", "solutions architect")) {
            String query = URLEncoder.encode(keyword, StandardCharsets.UTF_8);
            for (int start = 0; ; ) {
                String url = API + "search?domain=microsoft.com&query=" + query + "&location=India&start=" + start;
                JsonNode page;
                try {
                    page = get(url);
                } catch (BoardJson.HttpFailure error) {
                    if (error.status() != 429 || jobs.isEmpty()) {
                        throw error;
                    }
                    System.err.printf("Microsoft rate limit reached. Keeping %d postings already fetched.%n",
                            jobs.size());
                    return jobs;
                }
                List<Job> batch = parse(page);
                jobs.addAll(batch);
                start += batch.size();
                if (batch.isEmpty() || start >= page.path("count").asInt(start)) {
                    break;
                }
            }
        }
        return jobs;
    }

    List<Job> parse(JsonNode page) throws IOException {
        List<Job> jobs = new ArrayList<>();
        for (JsonNode posting : BoardJson.array(page, "positions")) {
            String id = text(posting, "id");
            if (!id.matches("[0-9]+")) {
                throw new IOException("Microsoft posting is missing a position ID");
            }
            StringJoiner locations = new StringJoiner(" / ");
            posting.path("locations").forEach(location -> locations.add(location.asText("")));
            jobs.add(BoardJson.job("careers", "microsoft", id, text(posting, "name"),
                    locations.toString(), "", ORIGIN + "/careers/job/" + id));
        }
        return jobs;
    }

    @Override
    public Job enrich(Job job) throws IOException, InterruptedException {
        String id = job.id().substring(job.id().lastIndexOf(':') + 1);
        String url = API + "position_details?domain=microsoft.com&position_id=" + id;
        JsonNode details = get(url);
        String description = BoardJson.plainText(text(details, "jobDescription"));
        if (description.isBlank()) {
            throw new IOException("Microsoft posting has no description");
        }
        return new Job(job.id(), job.company(), job.title(), job.location(), description, job.url());
    }

    private JsonNode get(String url) throws IOException, InterruptedException {
        Thread.sleep(Duration.ofSeconds(1));
        try {
            return json.readTree(BoardJson.get(client, url)).path("data");
        } catch (BoardJson.HttpFailure error) {
            if (error.status() != 429 || error.retryAfterSeconds() > 60) {
                throw error;
            }
            Thread.sleep(Duration.ofSeconds(Math.max(1, error.retryAfterSeconds())));
            return json.readTree(BoardJson.get(client, url)).path("data");
        }
    }
}
