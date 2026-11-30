package vn.musicbox;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import vn.musicbox.shared.storage.FileStorage;

/** Kho tệp trong bộ nhớ thay cho S3 khi test. */
public class InMemoryFileStorage implements FileStorage {

    private final Map<String, StoredFile> files = new ConcurrentHashMap<>();

    @Override
    public void put(String key, byte[] bytes, String contentType) {
        files.put(key, new StoredFile(bytes.clone(), contentType));
    }

    @Override
    public StoredFile get(String key) {
        StoredFile f = files.get(key);
        if (f == null) {
            throw new StoredFileNotFoundException(key);
        }
        return f;
    }

    @Override
    public void delete(String key) {
        files.remove(key);
    }

    public boolean contains(String key) {
        return files.containsKey(key);
    }
}
