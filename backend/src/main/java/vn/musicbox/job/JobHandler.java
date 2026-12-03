package vn.musicbox.job;

/** Handles one job type. Call models and external services outside transactions; only the result write uses a short one. */
public interface JobHandler {

    String type();

    void handle(Job job);
}
