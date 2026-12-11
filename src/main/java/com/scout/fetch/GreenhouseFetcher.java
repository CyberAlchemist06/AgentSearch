package com.scout.fetch;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.scout.model.Job;

import java.io.IOException;
import java.net.http.HttpClient;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

import static com.scout.fetch.BoardJson.text;

public final class GreenhouseFetcher implements JobFetcher {
    private static final String ENDPOINT = "https://boards-api.greenhouse.io/v1/boards/%s/jobs?content=true";
    private final HttpClient client;
    private final ObjectMapper json;

    public GreenhouseFetcher(HttpClient client, ObjectMapper json) {
        this.client = client;
        this.json = json;
    }

    @Override
    public List<Job> fetch(String boardToken) throws IOException, InterruptedException {
        return parse(boardToken, BoardJson.get(client, ENDPOINT, boardToken));
    }

    List<Job> parse(String token, String payload) throws IOException {
        JsonNode postings = json.readTree(payload).path("jobs");
        if (!postings.isArray()) {
            throw new IOException("Expected a Greenhouse jobs array");
        }
        List<Job> jobs = new ArrayList<>();
        for (JsonNode posting : postings) {
            var locations = new LinkedHashSet<String>();
            locations.add(text(posting.path("location"), "name"));
            for (JsonNode office : posting.path("offices")) {
                locations.add(text(office, "location"));
            }
            locations.remove("");
            jobs.add(BoardJson.job("greenhouse", token, text(posting, "id"), text(posting, "title"),
                    String.join(" / ", locations), BoardJson.plainText(text(posting, "content")),
                    text(posting, "absolute_url")));
        }
        return jobs;
    }
}
