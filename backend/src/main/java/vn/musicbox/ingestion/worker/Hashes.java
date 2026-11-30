package vn.musicbox.ingestion.worker;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Mã băm dữ liệu vào ({@code proposals.input_hash}) để chạy lại không sinh đề xuất trùng. */
public final class Hashes {

    private Hashes() {
    }

    public static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String sha256(String... parts) {
        return sha256(String.join("\u001f", parts).getBytes(StandardCharsets.UTF_8));
    }
}
