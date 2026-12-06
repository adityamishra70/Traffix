package in.aditya.project.traffix.analytics.model;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.time.Instant;

@Getter
@AllArgsConstructor
public class TimelinePoint {

    private Instant time;
    private long requests;
    private long serverErrors;
    private long rateLimited;
}
