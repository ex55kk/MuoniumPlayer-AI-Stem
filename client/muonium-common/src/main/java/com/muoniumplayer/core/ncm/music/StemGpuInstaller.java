package com.muoniumplayer.core.ncm.music;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Only a local, confirmed UI action may launch this installer. */
public final class StemGpuInstaller {
    private static final AtomicBoolean busy = new AtomicBoolean();
    private static final String PROBE = """
            import sys, pathlib, importlib.metadata as packages
            for line in pathlib.Path(sys.argv[1]).read_text(encoding='utf-8').splitlines():
                pkg, version = line.split()[0].split('==')
                if packages.version(pkg) != version: sys.exit(2)
            import numpy, onnxruntime as ort
            if 'CUDAExecutionProvider' not in ort.get_available_providers(): sys.exit(3)
            ort.preload_dlls()
            """;
    private StemGpuInstaller() {}

    public static void install() {
        if (!busy.compareAndSet(false,true)) return;
        Thread t = new Thread(() -> {
            try {
                String local = System.getenv("LOCALAPPDATA");
                if (local == null) {
                    StemEngine.message = "gpu.python";
                    return;
                }
                Path base = Path.of(local,"Programs","Python","Python313","python.exe");
                Path py = setup(base, Path.of("config","muonium").toAbsolutePath(),
                        stage -> StemEngine.message = "gpu." + stage);
                StemSettings.python = py.toString();
                StemSettings.device = "AUTO";
                StemSettings.save();
                StemEngine.message = "gpu.ready";
            } catch (Failure failure) {
                StemEngine.message = "gpu." + failure.reason;
            } catch (IOException | SecurityException failure) {
                StemEngine.message = "gpu.io";
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                StemEngine.message = "gpu.stopped";
            } finally {
                busy.set(false);
            }
        },"muonium-stem-install");
        t.setDaemon(true);
        t.start();
    }

    static Path setup(Path base, Path config, Consumer<String> status) throws IOException, InterruptedException {
        Files.createDirectories(config);
        Path root = config.resolve("stem-gpu");
        Path py = root.resolve("Scripts/python.exe");
        Path wheels = config.resolve("stem-gpu-wheels");
        Path pins = Files.createTempFile(config,"gpu-",".txt");
        try (var log = Files.newBufferedWriter(config.resolve("gpu-install.log"));
             var in = StemGpuInstaller.class.getResourceAsStream("/muonium/automix/gpu-windows.txt")) {
            if (in == null) throw new Failure("manifest");
            Files.copy(in,pins,StandardCopyOption.REPLACE_EXISTING);
            status.accept("checking");
            if (Files.isRegularFile(py)) {
                try {
                    execute(log,"check",py,"-c",PROBE,pins.toString());
                    return py;
                } catch (Failure incomplete) {
                    // Repair partial installs. A complete installation is never re-downloaded.
                }
            }
            if (!Files.isRegularFile(base)) throw new Failure("python");
            status.accept("creating");
            execute(log,"venv",base,"-m","venv",root.toString());
            var args = new ArrayList<>(List.of("-m","pip","--isolated","install","--only-binary=:all:",
                    "--disable-pip-version-check","--no-input","--timeout","60","--retries","3",
                    "--require-hashes","-r",pins.toString()));
            if (Files.isDirectory(wheels)) {
                status.accept("offline");
                args.addAll(List.of("--no-index","--find-links",wheels.toString()));
                execute(log,"offline",py,args.toArray(String[]::new));
            } else {
                status.accept("download");
                args.addAll(List.of("--index-url","https://pypi.org/simple"));
                try {
                    execute(log,"download",py,args.toArray(String[]::new));
                } catch (Failure failure) {
                    if (!List.of("network","index","timeout").contains(failure.reason)) throw failure;
                    status.accept("mirror");
                    args.set(args.size()-1,"https://pypi.tuna.tsinghua.edu.cn/simple");
                    execute(log,"mirror",py,args.toArray(String[]::new));
                }
            }
            status.accept("checking");
            execute(log,"check",py,"-c",PROBE,pins.toString());
            return py;
        } finally {
            Files.deleteIfExists(pins);
        }
    }

    static final class Failure extends IOException {
        final String reason;
        Failure(String reason) { super(reason); this.reason = reason; }
    }

    // Classify in memory. Never copy paths, URLs, proxy credentials or raw pip output to logs.
    static String classify(String line) {
        String s = line.toLowerCase(Locale.ROOT);
        if (s.contains("do not match the hashes") || s.contains("hash mismatch")) return "hash";
        if (s.contains("no space left") || s.contains("winerror 112")) return "space";
        if (s.contains("permission denied") || s.contains("winerror 5]") || s.contains("winerror 32]")) return "permission";
        if (s.contains("dll load failed") || s.contains("failed to load")) return "dll";
        if (s.contains("timeout") || s.contains("connection") || s.contains("proxyerror")
                || s.contains("sslerror") || s.contains("certificate_verify_failed")
                || s.contains("http error") || s.contains("incomplete-download")) return "network";
        if (s.contains("no matching distribution") || s.contains("could not find a version")) return "index";
        return null;
    }

    private static void execute(BufferedWriter log, String stage, Path exe, String... args)
            throws IOException, InterruptedException {
        log.write(stage + " started\n");
        log.flush();
        var cmd = new ArrayList<>(List.of(exe.toString(),"-I","-X","utf8"));
        cmd.addAll(List.of(args));
        Process child;
        try {
            child = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        } catch (IOException start) {
            log.write(stage + " launch failed\n");
            throw new Failure("launch");
        }
        String[] reason = {stage};
        Thread drain = new Thread(() -> {
            try (var reader = child.inputReader(StandardCharsets.UTF_8)) {
                for (String line; (line = reader.readLine()) != null;) {
                    String kind = classify(line);
                    if (kind != null && (reason[0].equals(stage) || !List.of("index","network").contains(kind)))
                        reason[0] = kind;
                }
            } catch (IOException ignored) { /* process exited */ }
        },"muonium-gpu-output");
        drain.setDaemon(true);
        drain.start();
        try {
            if (!child.waitFor(stage.equals("check") ? 2 : 45,TimeUnit.MINUTES)) {
                log.write(stage + " timeout\n");
                throw new Failure("timeout");
            }
            drain.join(3000);
            int code = child.exitValue();
            if (code != 0 && stage.equals("offline") && reason[0].equals("index")) reason[0] = "missing";
            log.write(stage + " exit=" + code + (code == 0 ? " ok" : " reason=" + reason[0]) + "\n");
            if (code != 0) throw new Failure(reason[0].equals("download") || reason[0].equals("mirror")
                    || reason[0].equals("offline") ? "pip" : reason[0]);
        } finally {
            if (child.isAlive()) child.destroyForcibly();
        }
    }
}
