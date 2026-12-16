package com.muoniumplayer.core.ncm.music;

import com.google.gson.*;
import yun.shan.mpsync.room.StemMix;
import java.nio.file.*;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/** Only read and write the file on the service thread. */
public final class StemSettings {
    private static final Path FILE = Path.of("config","muonium","stems.json");
    public static volatile StemMix local = StemMix.OFF, custom = StemMix.OFF.enable(true);
    public static volatile String device = "AUTO", python = "";
    public static volatile boolean follow = true;
    public static volatile int threads = 2, gpuMiB = 2048, cacheGiB = 8, ahead = 1;
    private static final AtomicBoolean dirty = new AtomicBoolean();

    private StemSettings() {}
    public static void save() { dirty.set(true); }
    static void load() {
        if (!Files.isRegularFile(FILE)) return;
        try {
            JsonObject o = JsonParser.parseString(Files.readString(FILE)).getAsJsonObject();
            local = StemMix.parse(o.getAsJsonObject("local"));
            custom = StemMix.parse(o.getAsJsonObject("custom"));
            follow = StemMix.flag(o,"follow");
            String mode = o.get("device").getAsString();
            if (List.of("AUTO","CPU","CUDA").contains(mode)) device = mode;
            threads = Math.max(1,StemMix.number(o,"threads",16));
            gpuMiB = Math.max(512,StemMix.number(o,"gpuMiB",16384));
            cacheGiB = Math.max(1,StemMix.number(o,"cacheGiB",128));
            ahead = StemMix.number(o,"ahead",8);
            python = o.get("python").getAsString();
        } catch (Exception e) { System.err.println("[Stems] Invalid stems.json"); }
    }
    static synchronized void flush() throws IOException {
        if (!dirty.getAndSet(false)) return;
        JsonObject o = new JsonObject();
        o.add("local",local.json());
        o.add("custom",custom.json());
        o.addProperty("follow",follow);
        o.addProperty("device",device);
        o.addProperty("threads",threads);
        o.addProperty("gpuMiB",gpuMiB);
        o.addProperty("cacheGiB",cacheGiB);
        o.addProperty("ahead",ahead);
        o.addProperty("python",python);
        Files.createDirectories(FILE.getParent());
        Path temp = FILE.resolveSibling("stems.json.tmp");
        Files.writeString(temp,new GsonBuilder().setPrettyPrinting().create().toJson(o));
        Files.move(temp,FILE,StandardCopyOption.REPLACE_EXISTING);
    }
}
