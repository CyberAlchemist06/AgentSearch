package com.scout.fetch;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.scout.filter.HardFilter;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CareerSiteParsingTest {
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void ashbyUsesSecondaryLocationsAndSkipsUnlistedPostings() throws IOException {
        var jobs = new AshbyFetcher(null, json).parse("snowflake", """
                {"jobs":[{"isListed":true,"id":"xyz","title":"Staff Software Engineer",
                          "location":"London","secondaryLocations":[{"location":"Pune",
                          "address":{"addressCountry":"IN"}}],"descriptionPlain":"Java and SQL",
                          "applyUrl":"https://jobs.ashbyhq.com/snowflake/xyz/application"},
                         {"isListed":false,"id":"hidden"}]}
                """);
        assertEquals(1, jobs.size());
        var job = jobs.getFirst();
        assertEquals("ashby:snowflake:xyz", job.id());
        assertEquals("London / Pune / India", job.location());
        assertEquals("Java and SQL", job.description());
        assertTrue(new HardFilter().matches(job));
    }

    @Test
    void amazonExtractsQualificationsAndRecognizesSeniorSdeTitles() throws IOException {
        var fetcher = new AmazonFetcher(null, json);
        var jobs = fetcher.parse(json.readTree("""
                {"jobs":[{"id_icims":"123","title":"SDE III, Payments","country_code":"IND",
                          "normalized_location":"Chennai, Tamil Nadu","job_path":"/en/jobs/123/sde-iii",
                          "description":"<p>Payments</p>","basic_qualifications":"<p>Enterprise Java</p>",
                          "preferred_qualifications":"<p>Kafka</p>"}]}
                """));
        var job = jobs.getFirst();
        assertEquals("careers:amazon:123", job.id());
        assertEquals("Payments Enterprise Java Kafka", job.description());
        assertEquals("https://www.amazon.jobs/en/jobs/123/sde-iii", job.url().toString());
        assertTrue(new HardFilter().matches(job));
    }

    @Test
    void microsoftMapsAllPostingLocationsAndCanonicalLink() throws IOException {
        var jobs = new MicrosoftFetcher(null, json).parse(json.readTree("""
                {"positions":[{"id":987654321,"name":"Principal Software Engineer",
                               "locations":["India, Telangana, Hyderabad","United States"]}]}
                """));
        var job = jobs.getFirst();
        assertEquals("careers:microsoft:987654321", job.id());
        assertEquals("https://apply.careers.microsoft.com/careers/job/987654321", job.url().toString());
        assertEquals("India, Telangana, Hyderabad / United States", job.location());
    }

    @Test
    void salesforceHandlesMultipleLocationsInTheIndiaFilteredSearch() throws IOException {
        var jobs = new SalesforceFetcher(null, json).parse(json.readTree("""
                {"jobPostings":[{"externalPath":"/job/India---Bangalore/Lead-MTS_JR42",
                                 "locationsText":"3 Locations","title":"Lead Member of Technical Staff"}]}
                """));
        var job = jobs.getFirst();
        assertEquals("careers:salesforce:JR42", job.id());
        assertEquals("3 Locations / India", job.location());
        assertTrue(new HardFilter().matches(job));
    }

    @Test
    void googleParsesDescriptionsFromThePublicSearchAndDetectsMissingData() throws IOException {
        var fetcher = new GoogleFetcher(null, json);
        var jobs = fetcher.parse("""
                <script>AF_initDataCallback({key: 'ds:1', hash: '2',
                  data:[[["123456","Staff Software Engineer",null,[null,"<p>Own architecture</p>"],
                    [null,"<p>Java and Kafka</p>"],null,null,"Google","en-US",
                    [["Hyderabad, Telangana, India"]],[null,"<p>Billing platform</p>"]]],null,1,20],
                  sideChannel: {}});</script>
                """);
        var job = jobs.getFirst();
        assertEquals("careers:google:123456", job.id());
        assertEquals("Billing platform Own architecture Java and Kafka", job.description());
        assertTrue(new HardFilter().matches(job));
        assertThrows(IOException.class, () -> fetcher.parse("<html>Unexpected response</html>"));
        assertFalse(new HardFilter().matches(new com.scout.model.Job(job.id(), job.company(),
                "Software Development Engineer III", job.location(), job.description(), job.url())));
    }
}
