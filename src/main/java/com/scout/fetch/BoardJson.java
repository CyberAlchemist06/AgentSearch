package com.scout.fetch;

import com.fasterxml.jackson.databind.JsonNode;
import com.scout.model.Job;
import org.jsoup.Jsoup;
import org.jsoup.parser.Parser;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

final class BoardJson {
    static final class HttpFailure extends IOException {
        private final int status;
        private final long retryAfterSeconds;

        HttpFailure(HttpResponse<?> response) {
            super("HTTP " + response.statusCode());
            status = response.statusCode();
            retryAfterSeconds = response.headers().firstValue("Retry-After")
                    .filter(value -> value.matches("[0-9]{1,9}"))
                    .map(Long::parseLong)
                    .orElse(15L);
        }

        int status() {
            return status;
        }

        long retryAfterSeconds() {
            return retryAfterSeconds;
        }
    }

    private BoardJson() {
    }

    static String get(HttpClient client, String endpoint, String token) throws IOException, InterruptedException {
        if (!token.matches("[a-zA-Z0-9_-]+")) {
            throw new IllegalArgumentException("Invalid job board token: " + token);
        }
        return get(client, endpoint.formatted(token));
    }

    static String get(HttpClient client, String url) throws IOException, InterruptedException {
        return send(client, HttpRequest.newBuilder(URI.create(url)).GET());
    }

    static String send(HttpClient client, HttpRequest.Builder builder) throws IOException, InterruptedException {
        var request = builder
                .timeout(Duration.ofSeconds(30))
                .header("Accept", "application/json, text/html;q=0.9")
                .header("User-Agent", "AgentSearch/1.0 (daily job scout)")
                .build();
        var response = client.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new HttpFailure(response);
        }
        return response.body();
    }

    static JsonNode array(JsonNode node, String field) throws IOException {
        JsonNode value = node.path(field);
        if (!value.isArray()) {
            throw new IOException("Expected a postings array at " + field);
        }
        return value;
    }

    static String plainText(String html) {
        // Greenhouse may return escaped markup. Unescape first only when the markup itself is escaped.
        String markup = html.contains("<") ? html : Parser.unescapeEntities(html, false);
        return Jsoup.parse(markup).text();
    }

    static String text(JsonNode node, String key) {
        return node.path(key).asText("").strip();
    }

    static Job job(String source, String token, String id, String title, String location,
                   String description, String url) throws IOException {
        try {
            URI uri = URI.create(url);
            if (id.isBlank() || title.isBlank() || uri.getHost() == null
                    || !("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))) {
                throw new IllegalArgumentException();
            }
            return new Job(source + ":" + token + ":" + id, token, title, location, description, uri);
        } catch (IllegalArgumentException error) {
            throw new IOException("Posting is missing a valid ID, title, or link", error);
        }
    }
}
