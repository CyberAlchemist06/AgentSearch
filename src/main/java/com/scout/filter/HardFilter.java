package com.scout.filter;

import com.scout.model.Job;

import java.util.regex.Pattern;

public final class HardFilter {
    private static final Pattern LOCATION = pattern(
            "\\b(?:India|Bengaluru|Bangalore|Hyderabad|Pune|Gurugram|Gurgaon|Mumbai)\\b");
    private static final Pattern LEVEL = pattern(
            "\\b(?:Senior|Sr|Staff|Principal|Lead|Architect|VP|Vice[\\s-]+President)\\b");
    private static final Pattern ENGINEERING = pattern(
            "\\b(?:Engineer(?:ing)?|Developer|Architect(?:ure)?|Technical|Software|SRE|DevOps)\\b");
    private static final Pattern EXCLUDED = pattern(
            "\\b(?:Intern(?:ship)?|Graduate|Sales|Marketing|Front[\\s-]*End|Mobile|Android|iOS)\\b");

    public boolean matches(Job job) {
        String title = job.title();
        return LOCATION.matcher(job.location()).find()
                && LEVEL.matcher(title).find()
                && ENGINEERING.matcher(title).find()
                && !EXCLUDED.matcher(title).find();
    }

    private static Pattern pattern(String regex) {
        return Pattern.compile(regex, Pattern.CASE_INSENSITIVE);
    }
}
