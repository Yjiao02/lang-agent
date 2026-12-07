package org.example.kg.pipeline;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class KgJobRegistry {

    public enum Status {
        RUNNING, DONE
    }

    public static class Job {
        public final String id = UUID.randomUUID().toString().substring(0, 8);
        public final Instant startedAt = Instant.now();
        public volatile Status status = Status.RUNNING;
        public volatile int total;
        public volatile int done;
        public volatile int failed;
        public final List<Map<String, Object>> papers = Collections.synchronizedList(new ArrayList<>());
    }

    private final Map<String, Job> jobs = new ConcurrentHashMap<>();

    public String create() {
        Job job = new Job();
        jobs.put(job.id, job);
        return job.id;
    }

    public void setTotal(String jobId, int total) {
        jobs.get(jobId).total = total;
    }

    public void record(String jobId, Map<String, Object> outcome, boolean failed) {
        Job job = jobs.get(jobId);
        job.papers.add(outcome);
        job.done++;
        if (failed) {
            job.failed++;
        }
    }

    public void finish(String jobId) {
        jobs.get(jobId).status = Status.DONE;
    }

    public Map<String, Object> view(String jobId) {
        Job job = jobs.get(jobId);
        if (job == null) {
            return Map.of("error", "unknown job " + jobId);
        }
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("jobId", job.id);
        view.put("status", job.status.name());
        view.put("total", job.total);
        view.put("done", job.done);
        view.put("failed", job.failed);
        view.put("startedAt", job.startedAt.toString());
        view.put("papers", List.copyOf(job.papers));
        return view;
    }
}
