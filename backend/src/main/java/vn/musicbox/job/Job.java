package vn.musicbox.job;

import java.util.UUID;

import tools.jackson.databind.JsonNode;

/** A claimed job (status RUNNING). {@code attempts} includes the current run. */
public record Job(long id, String type, JsonNode payload, int attempts, UUID claimToken) {

    public long longParam(String name) {
        JsonNode v = payload.get(name);
        if (v == null || !v.canConvertToLong()) {
            throw JobFailedException.permanent("Thiếu tham số " + name);
        }
        return v.asLong();
    }
}
