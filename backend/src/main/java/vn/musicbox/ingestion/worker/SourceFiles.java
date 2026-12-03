package vn.musicbox.ingestion.worker;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import vn.musicbox.job.JobFailedException;
import vn.musicbox.llm.LlmGateway.ImageInput;
import vn.musicbox.shared.storage.FileStorage;
import vn.musicbox.shared.storage.FileStorage.StoredFile;
import vn.musicbox.shared.storage.FileStorage.StoredFileNotFoundException;

/** Loads a source image from the file store for the model. */
@Component
@Profile("worker")
public class SourceFiles {

    private final FileStorage storage;

    public SourceFiles(FileStorage storage) {
        this.storage = storage;
    }

    public ImageInput image(String fileKey) {
        try {
            StoredFile file = storage.get(fileKey);
            String mime = file.contentType() == null || file.contentType().isBlank() ? "image/jpeg" : file.contentType();
            return new ImageInput(file.bytes(), mime);
        } catch (StoredFileNotFoundException e) {
            throw JobFailedException.permanent("Không tìm thấy ảnh " + fileKey + " trong kho tệp");
        }
    }
}
