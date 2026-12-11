package com.scout.fetch;

import com.scout.model.Job;

import java.io.IOException;
import java.util.List;

public interface JobFetcher {
    List<Job> fetch(String boardToken) throws IOException, InterruptedException;

    default Job enrich(Job job) throws IOException, InterruptedException {
        return job;
    }
}
