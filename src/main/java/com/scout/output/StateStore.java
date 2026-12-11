package com.scout.output;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.TreeSet;

public final class StateStore {
    private final Path path;

    public StateStore(Path path) {
        this.path = path;
    }

    public Set<String> load() throws IOException {
        Set<String> ids = new LinkedHashSet<>();
        try {
            for (String line : Files.readAllLines(path)) {
                if (!line.isBlank()) {
                    ids.add(line.strip());
                }
            }
        } catch (NoSuchFileException error) {
            return ids;
        }
        return ids;
    }

    public void save(Set<String> ids) throws IOException {
        String content = ids.isEmpty() ? "" : String.join("\n", new TreeSet<>(ids)) + "\n";
        AtomicText.write(path, content);
    }
}
