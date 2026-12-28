package net.citizensnpcs.util;

import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;

import net.citizensnpcs.api.util.DataKey;
import net.citizensnpcs.api.util.MemoryDataKey;
import net.citizensnpcs.api.util.Messaging;
import net.citizensnpcs.api.util.Storage;

/**
 * YAML {@link Storage} that writes through a temporary file and replaces the target atomically. All disk writes share a
 * single writer thread so overlapping saves cannot truncate {@code saves.yml}.
 */
public class AtomicYamlStorage implements Storage {
    private final Map<String, Object> data = new LinkedHashMap<>();
    private final File file;
    private final String header;
    private final boolean transformLists;

    public AtomicYamlStorage(File file) {
        this(file, null);
    }

    public AtomicYamlStorage(File file, String header) {
        this(file, header, true);
    }

    public AtomicYamlStorage(File file, String header, boolean transformLists) {
        this.file = file;
        this.header = header;
        this.transformLists = transformLists;
        if (!file.exists()) {
            try {
                File parent = file.getParentFile();
                if (parent != null) {
                    parent.mkdirs();
                }
                file.createNewFile();
            } catch (IOException e) {
                Messaging.severe("Could not create file: " + file.getName());
            }
            save();
        }
    }

    @SuppressWarnings("unchecked")
    private Object deepCopy(Object source) {
        if (source instanceof Map) {
            Map<String, Object> result = new LinkedHashMap<>();
            for (Map.Entry<String, Object> e : ((Map<String, Object>) source).entrySet()) {
                result.put(e.getKey(), deepCopy(e.getValue()));
            }
            return result;
        }
        if (source instanceof List) {
            List<Object> result = new ArrayList<>();
            for (Object item : (List<?>) source) {
                result.add(deepCopy(item));
            }
            return result;
        }
        return source;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> snapshotForSave() {
        Map<String, Object> toSave = (Map<String, Object>) deepCopy(data);
        if (transformLists) {
            transformMapsToLists(toSave);
        }
        return toSave;
    }

    private void doSave(boolean async) {
        final Map<String, Object> toSave = snapshotForSave();
        Future<?> future = WRITER.submit(() -> writeAtomically(toSave));
        if (!async) {
            await(future);
        }
    }

    private static void await(Future<?> future) {
        try {
            future.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            e.printStackTrace();
        } catch (ExecutionException e) {
            e.getCause().printStackTrace();
        }
    }

    private void writeAtomically(Map<String, Object> toSave) {
        DumperOptions options = new DumperOptions();
        options.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
        options.setPrettyFlow(true);
        Yaml yaml = new Yaml(options);

        File parent = file.getAbsoluteFile().getParentFile();
        File temp = new File(parent, file.getName() + ".tmp");
        try {
            if (parent != null) {
                parent.mkdirs();
            }
            try (Writer writer = Files.newBufferedWriter(temp.toPath(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
                if (header != null && !header.isEmpty()) {
                    writer.write("# " + header + "\n");
                }
                yaml.dump(toSave, writer);
                writer.flush();
            }
            try (FileOutputStream out = new FileOutputStream(temp, true)) {
                out.getFD().sync();
            }
            try {
                Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            e.printStackTrace();
            if (temp.exists() && !temp.equals(file)) {
                temp.delete();
            }
        }
    }

    @Override
    public boolean equals(Object obj) {
        return obj instanceof AtomicYamlStorage && Objects.equals(file, ((AtomicYamlStorage) obj).file);
    }

    @Override
    public DataKey getKey(String root) {
        return new MemoryDataKey(data).getRelative(root);
    }

    public File getFile() {
        return file;
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(file);
    }

    private boolean isSequentialIntKeys(Map<String, ?> map) {
        if (map.isEmpty())
            return false;
        int i = 0;
        while (map.containsKey(String.valueOf(i)))
            i++;
        return i == map.size();
    }

    @Override
    @SuppressWarnings("unchecked")
    public boolean load() {
        if (!file.exists())
            return false;
        try (FileReader reader = new FileReader(file)) {
            LoaderOptions options = new LoaderOptions();
            options.setCodePointLimit(64 * 1024 * 1024);
            Object loaded = new Yaml(options).load(reader);
            data.clear();
            if (loaded instanceof Map) {
                data.putAll((Map<String, Object>) deepCopy(loaded));
            }
            if (transformLists) {
                transformListsToMaps(data);
            }
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }

    @Override
    public void save() {
        doSave(false);
    }

    @Override
    public void saveAsync() {
        doSave(true);
    }

    /**
     * Waits for queued writes to finish. Used during plugin disable.
     */
    public static void awaitPendingWrites() {
        Future<?> barrier = WRITER.submit(() -> {
        });
        await(barrier);
    }

    /**
     * Drains queued writes. The writer thread stays available across plugin reloads.
     */
    public static void shutdownWriter() {
        awaitPendingWrites();
    }

    @Override
    public String toString() {
        return "AtomicYamlStorage{file=" + file + "}";
    }

    @SuppressWarnings("unchecked")
    private void transformListsToMaps(Map<String, Object> map) {
        for (Map.Entry<String, Object> entry : map.entrySet()) {
            Object value = entry.getValue();
            if (value instanceof Collection) {
                Map<String, Object> indexed = new LinkedHashMap<>();
                int i = 0;
                for (Object item : (Collection<?>) value) {
                    Object copied = deepCopy(item);
                    indexed.put(String.valueOf(i++), copied);
                    if (copied instanceof Map) {
                        transformListsToMaps((Map<String, Object>) copied);
                    }
                }
                entry.setValue(indexed);
            } else if (value instanceof Map) {
                Map<String, Object> mutable = new LinkedHashMap<>((Map<String, Object>) value);
                entry.setValue(mutable);
                transformListsToMaps(mutable);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private void transformMapsToLists(Map<String, Object> map) {
        for (Map.Entry<String, Object> entry : new ArrayList<>(map.entrySet())) {
            if (!(entry.getValue() instanceof Map))
                continue;
            Map<String, Object> child = (Map<String, Object>) entry.getValue();
            transformMapsToLists(child);
            if (!isSequentialIntKeys(child))
                continue;
            List<Object> list = new ArrayList<>(child.size());
            for (int i = 0; i < child.size(); i++) {
                list.add(child.get(String.valueOf(i)));
            }
            entry.setValue(list);
        }
    }

    private static final ExecutorService WRITER = Executors.newSingleThreadExecutor(new ThreadFactory() {
        private final AtomicInteger index = new AtomicInteger();

        @Override
        public Thread newThread(Runnable runnable) {
            Thread thread = new Thread(runnable, "Citizens-Save-Writer-" + index.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        }
    });
}
