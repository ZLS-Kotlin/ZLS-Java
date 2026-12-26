package com.zephy.zls.clipboard;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class ClipboardProcess {
    private static final String HELPER_CLASS = ClipboardHelperMain.class.getName();
    private static final long ANSWER_TIMEOUT_SECONDS = 30;
    private static final long EXIT_TIMEOUT_SECONDS = 10;
    private static final boolean WINDOWS = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");
    private static final boolean MAC = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac");

    private static Path helperClasspath;

    private ClipboardProcess() {
    }

    public static void copyPng(byte[] png) throws IOException, InterruptedException {
        List<String> command = List.of(
            javaExecutable(),
            "-Djava.awt.headless=false",
            "-Dapple.awt.UIElement=true",
            "-Xmx256m",
            "-cp", helperClasspath().toString(),
            HELPER_CLASS
        );
        Process process = new ProcessBuilder(command)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start();

        boolean finished = false;
        try {
            try (OutputStream stdin = process.getOutputStream()) {
                stdin.write(png);
            }
            String answer = readAnswer(process);
            if (!"OK".equals(answer)) {
                throw new IOException("Clipboard helper failed: " + (answer == null ? "no answer (exit code " + exitCode(process) + ")" : answer));
            }
            finished = true;
        } finally {
            if (!finished) {
                process.destroyForcibly();
            } else if (WINDOWS || MAC) {
                if (!process.waitFor(EXIT_TIMEOUT_SECONDS, TimeUnit.SECONDS)) process.destroyForcibly();
            }
        }
    }

    private static String readAnswer(Process process) throws IOException, InterruptedException {
        CompletableFuture<String> answer = CompletableFuture.supplyAsync(() -> {
            try (InputStream stdout = process.getInputStream();
                 BufferedReader reader = new BufferedReader(new InputStreamReader(stdout, StandardCharsets.UTF_8))) {
                return reader.readLine();
            } catch (IOException e) {
                return null;
            }
        });
        try {
            return answer.get(ANSWER_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            throw new IOException("Clipboard helper did not answer within " + ANSWER_TIMEOUT_SECONDS + "s");
        } catch (ExecutionException e) {
            throw new IOException("Reading the clipboard helper's answer failed", e.getCause());
        }
    }

    private static String exitCode(Process process) {
        try {
            return process.waitFor(1, TimeUnit.SECONDS) ? String.valueOf(process.exitValue()) : "still running";
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "unknown";
        }
    }

    private static String javaExecutable() {
        Path bin = Path.of(System.getProperty("java.home"), "bin");
        if (WINDOWS) {
            Path javaw = bin.resolve("javaw.exe");
            return (Files.isRegularFile(javaw) ? javaw : bin.resolve("java.exe")).toString();
        }
        return bin.resolve("java").toString();
    }

    private static synchronized Path helperClasspath() throws IOException {
        if (helperClasspath != null) return helperClasspath;
        String resource = HELPER_CLASS.replace('.', '/') + ".class";
        Path root = Files.createTempDirectory("zls-clipboard");
        Path classFile = root.resolve(resource);
        try (InputStream in = ClipboardProcess.class.getClassLoader().getResourceAsStream(resource)) {
            if (in == null) throw new IOException("Missing " + resource);
            Files.createDirectories(classFile.getParent());
            Files.copy(in, classFile);
        }
        List<Path> paths = new ArrayList<>();
        for (Path path = classFile; path != null && path.startsWith(root); path = path.getParent()) paths.add(path);
        Collections.reverse(paths);
        for (Path path : paths) path.toFile().deleteOnExit();
        helperClasspath = root;
        return root;
    }
}
