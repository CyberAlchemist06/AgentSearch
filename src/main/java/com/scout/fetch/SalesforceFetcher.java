package com.scout.fetch;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.scout.model.Job;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.scout.fetch.BoardJson.text;

public final class SalesforceFetcher implements JobFetcher {
    private static final String ORIGIN = "https://salesforce.wd12.myworkdayjobs.com";
    private static final String CAREER_SITE = "/External_Career_Site";
    private static final String API = ORIGIN + "/wday/cxs/salesforce" + CAREER_SITE;
    private static final String COUNTRY_FACET = "CF_-_REC_-_LRV_-_Job_Posting_Anchor_-_Country_from_Job_Posting_Location_Extended";
    private static final String INDIA_FACET = "c4f78be1a8f14da0ab49ce1162348a5e";
    private static final int PAGE_SIZE = 20;
    private final HttpClient client;
    private final ObjectMapper json;

    public SalesforceFetcher(HttpClient client, ObjectMapper json) {
        this.client = client;
        this.json = json;
    }

    @Override
    public List<Job> fetch(String boardToken) throws IOException, InterruptedException {
        List<Job> jobs = new ArrayList<>();
        for (int offset = 0; ; ) {
            String body = json.writeValueAsString(Map.of("appliedFacets", Map.of(COUNTRY_FACET, List.of(INDIA_FACET)),
                    "limit", PAGE_SIZE, "offset", offset, "searchText", ""));
            var request = HttpRequest.newBuilder(URI.create(API + "/jobs"))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body));
            JsonNode page = json.readTree(BoardJson.send(client, request));
            List<Job> batch = parse(page);
            jobs.addAll(batch);
            offset += batch.size();
            if (batch.isEmpty() || offset >= page.path("total").asInt(offset)) {
                return jobs;
            }
        }
    }

    List<Job> parse(JsonNode page) throws IOException {
        List<Job> jobs = new ArrayList<>();
        for (JsonNode posting : BoardJson.array(page, "jobPostings")) {
            String path = text(posting, "externalPath");
            int separator = path.lastIndexOf('_');
            if (!path.startsWith("/job/") || separator < 0) {
                throw new IOException("Salesforce posting is missing its requisition path");
            }
            String location = text(posting, "locationsText");
            if (!location.contains("India")) {
                location = location.isBlank() ? "India" : location + " / India";
            }
            jobs.add(BoardJson.job("careers", "salesforce", path.substring(separator + 1),
                    text(posting, "title"), location, "", ORIGIN + CAREER_SITE + path));
        }
        return jobs;
    }

    @Override
    public Job enrich(Job job) throws IOException, InterruptedException {
        String url = API + job.url().getRawPath().substring(CAREER_SITE.length());
        JsonNode details = json.readTree(BoardJson.get(client, url)).path("jobPostingInfo");
        String description = BoardJson.plainText(text(details, "jobDescription"));
        if (description.isBlank()) {
            throw new IOException("Salesforce posting has no description");
        }
        var locations = new ArrayList<String>();
        locations.add(text(details, "location"));
        details.path("additionalLocations").forEach(location -> locations.add(location.asText("")));
        locations.removeIf(String::isBlank);
        String location = locations.isEmpty() ? job.location() : String.join(" / ", locations);
        return new Job(job.id(), job.company(), job.title(), location, description, job.url());
    }
}
