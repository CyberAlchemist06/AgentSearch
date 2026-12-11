package com.scout.fetch;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.scout.model.Job;

import java.io.IOException;
import java.net.http.HttpClient;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.StringJoiner;

import static com.scout.fetch.BoardJson.plainText;
import static com.scout.fetch.BoardJson.text;

public final class LeverFetcher implements JobFetcher {
    private static final String ENDPOINT = "https://api.lever.co/v0/postings/%s?mode=json";
    private final HttpClient client;
    private final ObjectMapper json;

    public LeverFetcher(HttpClient client, ObjectMapper json) {
        this.client = client;
        this.json = json;
    }

    @Override
    public List<Job> fetch(String boardToken) throws IOException, InterruptedException {
        return parse(boardToken, BoardJson.get(client, ENDPOINT, boardToken));
    }

    List<Job> parse(String token, String payload) throws IOException {
        JsonNode postings = json.readTree(payload);
        if (!postings.isArray()) {
            throw new IOException("Expected a Lever postings array");
        }
        List<Job> jobs = new ArrayList<>();
        for (JsonNode posting : postings) {
            JsonNode categories = posting.path("categories");
            var locations = new LinkedHashSet<String>();
            locations.add(text(categories, "location"));
            for (JsonNode location : categories.path("allLocations")) {
                locations.add(location.asText("").strip());
            }
            if ("IN".equalsIgnoreCase(text(posting, "country"))) {
                locations.add("India");
            }
            locations.remove("");
            StringJoiner description = new StringJoiner("\n");
            description.add(descriptionPart(posting, "description"));
            for (JsonNode list : posting.path("lists")) {
                description.add(plainText(text(list, "text")) + ": " + plainText(text(list, "content")));
            }
            description.add(descriptionPart(posting, "additional"));
            String applyUrl = text(posting, "applyUrl");
            jobs.add(BoardJson.job("lever", token, text(posting, "id"), text(posting, "text"),
                    String.join(" / ", locations), description.toString().strip(),
                    applyUrl.isBlank() ? text(posting, "hostedUrl") : applyUrl));
        }
        return jobs;
    }

    private static String descriptionPart(JsonNode posting, String field) {
        String plain = text(posting, field + "Plain");
        return plain.isBlank() ? plainText(text(posting, field)) : plain;
    }
}
