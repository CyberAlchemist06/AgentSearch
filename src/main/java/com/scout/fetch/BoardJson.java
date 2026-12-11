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
    private BoardJson() {
    }

    static String get(HttpClient client, String endpoint, String token) throws IOException, InterruptedException {
        if (!token.matches("[a-zA-Z0-9_-]+")) {
            throw new IllegalArgumentException("Invalid job board token: " + token);
        }
        var request = HttpRequest.newBuilder(URI.create(endpoint.formatted(token)))
                .timeout(Duration.ofSeconds(30))
                .header("Accept", "application/json")
                .GET()
                .build();
        var response = client.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IOException("HTTP " + response.statusCode());
        }
        return response.body();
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
