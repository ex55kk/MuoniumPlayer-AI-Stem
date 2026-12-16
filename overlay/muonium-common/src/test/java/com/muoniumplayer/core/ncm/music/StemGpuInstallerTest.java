package com.muoniumplayer.core.ncm.music;

import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class StemGpuInstallerTest {
    @TempDir Path dir;

    @Test void classifyWithoutEchoingPrivateOutput() {
        assertEquals("network",StemGpuInstaller.classify("ProxyError at https://user:pass@example.invalid"));
        assertEquals("space",StemGpuInstaller.classify("[Errno 28] No space left on device"));
        assertEquals("hash",StemGpuInstaller.classify("THESE PACKAGES DO NOT MATCH THE HASHES"));
        assertEquals("permission",StemGpuInstaller.classify("[WinError 5]"));
        assertEquals("index",StemGpuInstaller.classify("No matching distribution found"));
        assertEquals("dll",StemGpuInstaller.classify("DLL load failed"));
    }

    @Test void missingPythonIsActionable() {
        var failure = assertThrows(StemGpuInstaller.Failure.class,
                () -> StemGpuInstaller.setup(dir.resolve("missing.exe"),dir,x -> {}));
        assertEquals("python",failure.reason);
    }

    @Test void realOfflineInstallAndReuse() throws Exception {
        String base = System.getenv("STEM_TEST_BASE"), wheels = System.getenv("STEM_TEST_WHEELS");
        Assumptions.assumeTrue(base != null && wheels != null);
        Path config = dir.resolve("中文 实例/config/muonium");
        Path staging = Files.createDirectories(config.resolve("stem-gpu-wheels"));
        try (var files = Files.list(Path.of(wheels))) {
            for (Path f : files.toList()) {
                Path dst = staging.resolve(f.getFileName());
                try { Files.createLink(dst,f); }
                catch (java.io.IOException ex) { Files.copy(f,dst); }
            }
        }
        List<String> stages = new ArrayList<>();
        Path exe = StemGpuInstaller.setup(Path.of(base),config,stages::add);
        assertTrue(Files.isRegularFile(exe));
        assertEquals(List.of("checking","creating","offline","checking"),stages);
        stages.clear();
        assertEquals(exe,StemGpuInstaller.setup(dir.resolve("missing.exe"),config,stages::add));
        assertEquals(List.of("checking"),stages);
        assertTrue(Files.readString(config.resolve("gpu-install.log")).contains("check exit=0 ok"));
    }
}
