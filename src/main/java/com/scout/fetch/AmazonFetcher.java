package com.scout.fetch;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.scout.model.Job;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.util.ArrayList;
import java.util.List;

import static com.scout.fetch.BoardJson.text;

public final class AmazonFetcher implements JobFetcher {
    private static final String ORIGIN = "https://www.amazon.jobs";
    private static final int PAGE_SIZE = 50;
    private static final String SEARCH = ORIGIN + "/en/search.json?normalized_country_code%5B%5D=IND"
            + "&category%5B%5D=software-development&category%5B%5D=solutions-architect&sort=recent"
            + "&result_limit=" + PAGE_SIZE + "&offset=";
    private final HttpClient client;
    private final ObjectMapper json;

    public AmazonFetcher(HttpClient client, ObjectMapper json) {
        this.client = client;
        this.json = json;
    }

    @Override
    public List<Job> fetch(String boardToken) throws IOException, InterruptedException {
        List<Job> jobs = new ArrayList<>();
        for (int offset = 0; ; ) {
            JsonNode page = json.readTree(BoardJson.get(client, SEARCH + offset));
            List<Job> batch = parse(page);
            jobs.addAll(batch);
            offset += batch.size();
            if (batch.isEmpty() || offset >= page.path("hits").asInt(offset)) {
                return jobs;
            }
        }
    }

    List<Job> parse(JsonNode page) throws IOException {
        List<Job> jobs = new ArrayList<>();
        for (JsonNode posting : BoardJson.array(page, "jobs")) {
            String location = text(posting, "normalized_location");
            if (location.isBlank()) {
                location = text(posting, "location");
            }
            if ("IND".equalsIgnoreCase(text(posting, "country_code"))) {
                location = location + " / India";
            }
            String description = text(posting, "description") + "\n" + text(posting, "basic_qualifications")
                    + "\n" + text(posting, "preferred_qualifications");
            String jobPath = text(posting, "job_path");
            if (!jobPath.startsWith("/en/jobs/")) {
                throw new IOException("Amazon posting is missing its public job path");
            }
            jobs.add(BoardJson.job("careers", "amazon", text(posting, "id_icims"), text(posting, "title"),
                    location, BoardJson.plainText(description), URI.create(ORIGIN).resolve(jobPath).toString()));
        }
        return jobs;
    }
}
