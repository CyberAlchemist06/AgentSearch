package com.scout.output;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;
import java.util.UUID;

public final class TelegramNotifier {
    private final HttpClient client;
    private final ObjectMapper json;

    public TelegramNotifier(HttpClient client, ObjectMapper json) {
        this.client = client;
        this.json = json;
    }

    public void notify(Path digest, String token, String chatId) throws InterruptedException {
        if (token == null || token.isBlank() || chatId == null || chatId.isBlank()) {
            return;
        }
        if (!token.matches("[0-9]+:[a-zA-Z0-9_-]+") || !chatId.matches("-?[0-9]+|@[a-zA-Z0-9_]+")) {
            System.err.println("Telegram notification skipped because the token or chat ID format is invalid.");
            return;
        }
        try {
            String boundary = UUID.randomUUID().toString();
            String header = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"chat_id\"\r\n\r\n"
                    + chatId + "\r\n--" + boundary
                    + "\r\nContent-Disposition: form-data; name=\"document\"; filename=\"daily_matches.md\""
                    + "\r\nContent-Type: text/markdown; charset=UTF-8\r\n\r\n";
            var body = HttpRequest.BodyPublishers.concat(HttpRequest.BodyPublishers.ofString(header),
                    HttpRequest.BodyPublishers.ofFile(digest),
                    HttpRequest.BodyPublishers.ofString("\r\n--" + boundary + "--\r\n"));
            var request = HttpRequest.newBuilder(URI.create("https://api.telegram.org/bot" + token + "/sendDocument"))
                    .timeout(Duration.ofSeconds(30))
                    .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                    .POST(body)
                    .build();
            var response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200 || !json.readTree(response.body()).path("ok").asBoolean()) {
                System.err.println("Telegram notification failed (HTTP " + response.statusCode() + ").");
            }
        } catch (IOException error) {
            System.err.println("Telegram notification failed.");
        }
    }
}
