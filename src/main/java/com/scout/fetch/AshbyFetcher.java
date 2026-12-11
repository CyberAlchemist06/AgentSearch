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

public final class AshbyFetcher implements JobFetcher {
    private static final String ENDPOINT = "https://api.ashbyhq.com/posting-api/job-board/%s";
    private final HttpClient client;
    private final ObjectMapper json;

    public AshbyFetcher(HttpClient client, ObjectMapper json) {
        this.client = client;
        this.json = json;
    }

    @Override
    public List<Job> fetch(String boardToken) throws IOException, InterruptedException {
        return parse(boardToken, BoardJson.get(client, ENDPOINT, boardToken));
    }

    List<Job> parse(String token, String payload) throws IOException {
        List<Job> jobs = new ArrayList<>();
        for (JsonNode posting : BoardJson.array(json.readTree(payload), "jobs")) {
            if (!posting.path("isListed").asBoolean()) {
                continue;
            }
            var locations = new LinkedHashSet<String>();
            addLocation(locations, posting);
            for (JsonNode secondary : posting.path("secondaryLocations")) {
                addLocation(locations, secondary);
            }
            locations.remove("");
            String description = text(posting, "descriptionPlain");
            String hostedUrl = text(posting, "jobUrl");
            String applyUrl = text(posting, "applyUrl");
            jobs.add(BoardJson.job("ashby", token, text(posting, "id"), text(posting, "title"),
                    String.join(" / ", locations), description.isBlank()
                            ? BoardJson.plainText(text(posting, "descriptionHtml")) : description,
                    applyUrl.isBlank() ? hostedUrl : applyUrl));
        }
        return jobs;
    }

    private static void addLocation(LinkedHashSet<String> locations, JsonNode posting) {
        locations.add(text(posting, "location"));
        String country = text(posting.path("address").path("postalAddress"), "addressCountry");
        if (country.isBlank()) {
            country = text(posting.path("address"), "addressCountry");
        }
        locations.add("IN".equalsIgnoreCase(country) ? "India" : country);
    }
}
