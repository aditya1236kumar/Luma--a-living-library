package com.luma.documents;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Component;
import static com.luma.documents.TextChunks.*;

@Component
class PdfReader {
    List<String> extract(byte[] bytes) throws IOException {
        var args = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Xmx160m", "-XX:ActiveProcessorCount=1", "-Djava.awt.headless=true",
                "-cp", System.getProperty("java.class.path")));
        if (getClass().getClassLoader().getClass().getName().contains("LaunchedClassLoader")) {
            args.add("-Dloader.main=" + PdfWorker.class.getName());
            args.add("org.springframework.boot.loader.launch.PropertiesLauncher");
        } else {
            args.add(PdfWorker.class.getName());
        }
        ProcessBuilder builder = new ProcessBuilder(args).redirectError(ProcessBuilder.Redirect.DISCARD);
        builder.environment().keySet().removeIf(k -> !Set.of("SYSTEMROOT","WINDIR","TEMP","TMP","LANG","PATH")
                .contains(k.toUpperCase(Locale.ROOT)));
        Process process = builder.start();
        try (var executor = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            var result = executor.submit(() -> {
                try (var out = process.getOutputStream()) { out.write(bytes); }
                try (var input = new DataInputStream(process.getInputStream())) {
                    int count = input.readInt();
                    if (count == -1) throw new Rejected(input.readUTF());
                    if (count < 1 || count > MAX_PAGES) throw new IOException("Invalid page count");
                    var pages = new ArrayList<String>();
                    int remaining = MAX_TEXT * 4;
                    for (int i = 0; i < count; i++) {
                        int size = input.readInt();
                        if (size < 0 || size > remaining) throw new IOException("Invalid text size");
                        remaining -= size;
                        byte[] data = new byte[size];
                        input.readFully(data);
                        pages.add(new String(data, StandardCharsets.UTF_8));
                    }
                    return pages;
                }
            });
            try {
                return result.get(90, TimeUnit.SECONDS);
            } catch (java.util.concurrent.ExecutionException error) {
                if (error.getCause() instanceof Rejected rejected) throw rejected;
                throw new IOException("PDF worker stopped", error);
            } catch (java.util.concurrent.TimeoutException timeout) {
                throw new Rejected("PDF_TIMEOUT");
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IOException(interrupted);
            } finally {
                process.destroyForcibly();
            }
        }
    }
}
