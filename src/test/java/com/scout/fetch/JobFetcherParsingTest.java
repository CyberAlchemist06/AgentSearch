package com.scout.fetch;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JobFetcherParsingTest {
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void greenhouseMapsNumericIdMultipleOfficesAndEscapedMarkup() throws IOException {
        var jobs = new GreenhouseFetcher(null, json).parse("cloudflare", """
                {"jobs":[{"id":42,"title":"Staff Software Engineer","location":{"name":"Hybrid"},
                          "offices":[{"name":"Pune","location":"Pune, India"}],
                          "content":"&lt;p&gt;Java &amp;amp; Kafka&lt;/p&gt;",
                          "absolute_url":"https://example.com/42"}]}
                """);
        var job = jobs.getFirst();
        assertEquals("greenhouse:cloudflare:42", job.id());
        assertEquals("Staff Software Engineer", job.title());
        assertEquals("Hybrid / Pune, India", job.location());
        assertEquals("Java & Kafka", job.description());
        assertEquals(URI.create("https://example.com/42"), job.url());
    }

    @Test
    void leverIncludesSecondaryLocationsRequirementsAndApplicationUrl() throws IOException {
        var jobs = new LeverFetcher(null, json).parse("example", """
                [{"id":"abc","text":"Principal Engineer","country":"IN",
                  "categories":{"location":"Remote","allLocations":["Remote","Bengaluru"]},
                  "descriptionPlain":"Enterprise Java",
                  "lists":[{"text":"Requirements","content":"<li>SQL &amp; Solace</li>"}],
                  "additional":"<p>Payments</p>",
                  "hostedUrl":"https://example.com/abc","applyUrl":"https://example.com/abc/apply"}]
                """);
        var job = jobs.getFirst();
        assertEquals("lever:example:abc", job.id());
        assertEquals("Remote / Bengaluru / India", job.location());
        assertEquals("Enterprise Java\nRequirements: SQL & Solace\nPayments", job.description());
        assertEquals(URI.create("https://example.com/abc/apply"), job.url());
    }

    @Test
    void handlesEmptyBoardsAndRejectsUnexpectedPayloads() throws IOException {
        var greenhouse = new GreenhouseFetcher(null, json);
        var lever = new LeverFetcher(null, json);
        assertTrue(greenhouse.parse("example", "{\"jobs\":[]}").isEmpty());
        assertTrue(lever.parse("example", "[]").isEmpty());
        assertThrows(IOException.class, () -> greenhouse.parse("example", "{}"));
        assertThrows(IOException.class, () -> lever.parse("example", "{}"));
    }
}
