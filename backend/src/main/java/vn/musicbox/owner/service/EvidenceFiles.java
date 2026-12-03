package vn.musicbox.owner.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;
import java.util.function.Supplier;

import org.springframework.stereotype.Component;

import vn.musicbox.ingestion.service.SourceAdminService;
import vn.musicbox.shared.exception.ApiException;
import vn.musicbox.shared.storage.FileStorage;
import vn.musicbox.shared.storage.FileStorage.StoredFile;
import vn.musicbox.shared.storage.FileStorage.StoredFileNotFoundException;

/** Ownership evidence (image or PDF, max 10 MB) in S3; type detected from magic bytes. */
@Component
public class EvidenceFiles {

    private final FileStorage storage;
    private final Clock clock;

    public EvidenceFiles(FileStorage storage, Clock clock) {
        this.storage = storage;
        this.clock = clock;
    }

    public String store(byte[] bytes) {
        String mime = type(bytes);
        LocalDate today = LocalDate.now(clock);
        String ext = switch (mime) {
            case "application/pdf" -> "pdf";
            case "image/png" -> "png";
            case "image/webp" -> "webp";
            default -> "jpg";
        };
        String key = "evidence/%d/%02d/%s.%s".formatted(today.getYear(), today.getMonthValue(), UUID.randomUUID(), ext);
        storage.put(key, bytes, mime);
        return key;
    }

    public StoredFile get(String key) {
        try {
            return storage.get(key);
        } catch (StoredFileNotFoundException e) {
            throw ApiException.notFound("EVIDENCE_NOT_FOUND", "Không tìm thấy tệp bằng chứng");
        }
    }

    /** Runs {@code work}; deletes the stored file if it fails. */
    public <T> T orDelete(String key, Supplier<T> work) {
        try {
            return work.get();
        } catch (RuntimeException e) {
            if (key != null) {
                try {
                    storage.delete(key);
                } catch (RuntimeException ignored) {
                    // an orphaned file only wastes space
                }
            }
            throw e;
        }
    }

    static String type(byte[] b) {
        if (b != null && b.length > 5 && b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F' && b[4] == '-') {
            if (b.length > SourceAdminService.MAX_IMAGE_BYTES) {
                throw ApiException.badRequest("EVIDENCE_TOO_LARGE", "Tệp lớn hơn 10 MB");
            }
            return "application/pdf";
        }
        try {
            return SourceAdminService.imageType(b);
        } catch (ApiException e) {
            if ("IMAGE_TYPE".equals(e.code())) {
                throw ApiException.badRequest("EVIDENCE_TYPE", "Bằng chứng phải là ảnh JPG, PNG, WebP hoặc tệp PDF");
            }
            throw e;
        }
    }
}
