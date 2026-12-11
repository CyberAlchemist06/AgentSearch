package com.scout.filter;

import com.scout.model.Job;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.net.URI;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HardFilterTest {
    @ParameterizedTest
    @CsvSource({
            "Staff Software Engineer, Bengaluru Karnataka, true",
            "Principal Developer, HYDERABAD, true",
            "Tech Lead - Engineering, Pune, true",
            "Solutions Architect, Gurugram, true",
            "Vice President of Engineering, Mumbai, true",
            "Senior Member of Technical Staff, Remote - India, true",
            "Staff Software Engineer, 'London / Bangalore', true",
            "Senior Engineer, Chennai India, true",
            "Staff Software Engineer, Remote, false",
            "Staff Software Engineer, Remote APAC, false",
            "Senior Engineer, Indianapolis, false",
            "Senior Engineer, San Francisco, false",
            "Software Engineer, Pune, false",
            "Principal Graduate Engineer, Bengaluru, false",
            "Senior Engineer Intern, Bengaluru, false",
            "Senior Sales Engineer, Mumbai, false",
            "Lead Marketing Engineer, Pune, false",
            "Lead Front-End Engineer, Gurugram, false",
            "Staff Mobile Engineer, Remote India, false",
            "VP Finance, Mumbai, false"
    })
    void filtersByLocationAndEngineeringSeniority(String title, String location, boolean expected) {
        Job job = new Job("test:board:1", "board", title, location, "", URI.create("https://example.com/job"));
        assertEquals(expected, new HardFilter().matches(job));
    }
}
