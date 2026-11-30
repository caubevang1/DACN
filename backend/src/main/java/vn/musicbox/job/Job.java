package vn.musicbox.job;

import tools.jackson.databind.JsonNode;

/** Một tác vụ đã được worker nhận (status = RUNNING). {@code attempts} tính cả lần đang chạy. */
public record Job(long id, String type, JsonNode payload, int attempts) {

    public long longParam(String name) {
        JsonNode v = payload.get(name);
        if (v == null || !v.canConvertToLong()) {
            throw JobFailedException.permanent("Thiếu tham số " + name);
        }
        return v.asLong();
    }
}
