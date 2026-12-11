package dev.codexpocket;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Comparator;
import java.util.Iterator;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import java.util.stream.Stream;

final class ProjectArchive {
    private static final long SIZE_LIMIT = 256L * 1024 * 1024;
    private static final int ENTRY_LIMIT = 10_000;

    private ProjectArchive() {}

    static Path read(InputStream source, Path projects) throws IOException {
        Path work = Files.createTempDirectory(projects, "Project-");
        boolean complete = false;
        try (ZipInputStream zip = new ZipInputStream(new BufferedInputStream(source))) {
            byte[] buffer = new byte[32 * 1024];
            long size = 0;
            int count = 0;
            for (ZipEntry entry; (entry = zip.getNextEntry()) != null;) {
                if (++count > ENTRY_LIMIT) throw new IOException("The ZIP contains too many entries.");
                Path relative = Paths.get(entry.getName());
                Path file = work.resolve(relative).normalize();
                if (relative.isAbsolute() || !file.startsWith(work) || file.equals(work)) {
                    throw new IOException("The ZIP contains a path outside the project.");
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(file);
                } else {
                    Files.createDirectories(file.getParent());
                    try (OutputStream target = Files.newOutputStream(file,
                             java.nio.file.StandardOpenOption.CREATE_NEW,
                             java.nio.file.StandardOpenOption.WRITE)) {
                        for (int bytes; (bytes = zip.read(buffer)) != -1;) {
                            size += bytes;
                            if (size > SIZE_LIMIT) throw new IOException("The expanded ZIP is larger than 256 MiB.");
                            target.write(buffer, 0, bytes);
                        }
                    }
                }
                zip.closeEntry();
            }
            if (count == 0) throw new IOException("The ZIP is empty or invalid.");
            complete = true;
            return work;
        } finally {
            if (!complete) {
                try (Stream<Path> paths = Files.walk(work)) {
                    Iterator<Path> reverse = paths.sorted(Comparator.reverseOrder()).iterator();
                    while (reverse.hasNext()) Files.deleteIfExists(reverse.next());
                }
            }
        }
    }

    static void write(Path project, OutputStream destination) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(destination));
             Stream<Path> paths = Files.walk(project)) {
            Iterator<Path> files = paths.iterator();
            while (files.hasNext()) {
                Path file = files.next();
                if (file.equals(project) || Files.isSymbolicLink(file)) continue;
                String name = project.relativize(file).toString();
                if (Files.isDirectory(file)) {
                    zip.putNextEntry(new ZipEntry(name + "/"));
                } else if (Files.isRegularFile(file)) {
                    zip.putNextEntry(new ZipEntry(name));
                    Files.copy(file, zip);
                } else {
                    continue;
                }
                zip.closeEntry();
            }
        }
    }
}
