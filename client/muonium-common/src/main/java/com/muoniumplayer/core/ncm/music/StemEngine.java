package com.muoniumplayer.core.ncm.music;

import com.muoniumplayer.automix.model.FoliaModelManager;
import com.muoniumplayer.automix.model.FoliaModelManager.Kind;
import com.muoniumplayer.core.ncm.music.dto.Music;
import com.muoniumplayer.party.StemSync;
import yun.shan.mpsync.room.StemMix;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** Control, cache read-ahead, authorized queue preparation and inference have separate owners. */
public final class StemEngine {
    private static final Path DIR = Path.of("config","muonium","stem-cache-v1");
    private static final Path PAUSE = DIR.resolve("pause");
    private static final Set<Job> decks = new CopyOnWriteArraySet<>();
    private static final Queue<Job> queue = new ConcurrentLinkedQueue<>();
    private static final Queue<StemCache> deletions = new ConcurrentLinkedQueue<>();
    private static volatile Job running;
    private static volatile boolean paused;
    private static volatile boolean started;
    private static volatile int generation;
    private static volatile long used;
    public static volatile String message = "", device = "—", models = "—";
    public static volatile boolean capable;
    private static volatile File python;
    private static volatile int freeMiB;

    private StemEngine() {}
    private static Thread worker(String name,Runnable action) {
        Thread t = new Thread(action,"muonium-stem-"+name);
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
        return t;
    }
    public static synchronized void start() {
        if (started) return;
        started = true;
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            Job work=running;
            Process child=work==null ? null : work.process;
            if (child!=null) child.destroyForcibly();
            try { StemSettings.flush(); } catch (IOException ignored) { }
        },"muonium-stem-close"));
        worker("service",() -> {
            StemSettings.load();
            if (!Files.exists(Path.of("config","muonium","stems.json"))) StemSettings.save();
            worker("reader",StemEngine::reader);
            worker("inference",StemEngine::pipeline);
            worker("queue",StemEngine::prefetch);
            Job previous = null;
            long next = 0;
            while (sleep(25)) {
                try {
                    Job now = current();
                    if (previous != now) {
                        previous = now;
                        generation++;
                        queue.clear();
                    }
                    StemSync.tick();
                    StemMix out = StemSync.output();
                    for (Job job : decks) job.mixer.target(job.cancelled || job.failed ? StemMix.OFF : out);
                    Job work = running;
                    if (work != null && paused) work.heartbeat = System.currentTimeMillis();
                    if (work != null && (work.cancelled || work.heartbeat>0 && System.currentTimeMillis()-work.heartbeat>180000 || !StemSync.requested().enabled()
                            || now!=null && now!=work && now.pending() && !work.key.equals(now.key))) {
                        Process p = work.process;
                        if (p != null) p.destroyForcibly();
                    }
                    if (System.currentTimeMillis()<next) continue;
                    next = System.currentTimeMillis()+400;
                    Files.createDirectories(DIR);
                    if (paused) {
                        if (!Files.exists(PAUSE)) Files.writeString(PAUSE,"");
                    } else if (Files.exists(PAUSE)) Files.deleteIfExists(PAUSE);
                    StemSettings.flush();
                    File py = StemSettings.python.isBlank() ? FoliaModelManager.pythonExecutable() : new File(StemSettings.python);
                    if (py==null || !py.isFile()) py=FoliaModelManager.pythonExecutable();
                    python = py;
                    boolean installed = FoliaModelManager.isInstalled(Kind.HTDEMUCS);
                    capable = installed && py!=null && py.isFile();
                    models = FoliaModelManager.statusLabel(Kind.HTDEMUCS)+"  ·  "+
                            (StemSettings.python.isBlank() ? FoliaModelManager.statusLabel(Kind.RUNTIME)
                                    : capable ? "Python ✓" : "Python ?");
                } catch (Exception ex) { message = "设置读写失败 · "+ex.getClass().getSimpleName(); }
            }
        });
    }

    private static boolean sleep(long ms) {
        try { Thread.sleep(ms); return true; }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); return false; }
    }
    static final class Job {
        final String key;
        final File source;
        final ProgressiveMusic stream;
        final StemMixer mixer;
        final java.lang.ref.WeakReference<AudioPlayer> owner;
        volatile int frames, total;
        volatile boolean complete, cancelled, failed;
        volatile String state = "待处理", speed = "—";
        volatile StemCache cache;
        volatile Process process;
        volatile long heartbeat;

        Job(AudioPlayer player,Music song,File source) {
            this.source = source;
            owner = new java.lang.ref.WeakReference<>(player);
            key = song == null ? source.getName() : song.getStableKey();
            mixer = player == null ? null : player.player.stemMixer();
            stream = player == null ? null : player.stemStream();
        }
        boolean pending() { return !cancelled && !complete && !failed; }
        boolean live() {
            AudioPlayer p = owner.get();
            return p!=null && p.stemJob==this;
        }
        StemCache.Input input() throws IOException {
            if (stream != null) {
                var pcm = stream.stemPcm();
                if (stream.failure()!=null) throw new IOException("Stream interrupted");
                return new StemCache.Input(pcm.spoolPath(),0,pcm.availableFrames(),2,pcm.RATE,"f4");
            }
            try (var r = PcmWindowReader.open(source)) {
                if (r==null || r.channels()>2 || !List.of("f4","i2","i4").contains(r.sampleType()))
                    throw new IOException("Unsupported decoded PCM");
                return new StemCache.Input(source.toPath(),r.offset(),r.frames(),r.channels(),r.sampleRate(),r.sampleType());
            }
        }
    }
    static Job register(AudioPlayer player, Music song) {
        start();
        Job job = new Job(player,song,player.getSourceFile());
        player.stemJob = job;
        decks.add(job);
        return job;
    }
    private static Job current() {
        AudioPlayer player = CloudMusic.player;
        return player==null ? null : player.stemJob;
    }
    public static boolean isCurrent(Music song) {
        Job j=current();
        return j!=null && song!=null && j.key.equals(song.getStableKey());
    }
    public static int progress() {
        Job j = current();
        return j==null || j.total<=0 ? 0 : j.complete ? 100 : (int)Math.min(99,j.frames*100L/j.total);
    }
    public static boolean failed() {
        Job j = current();
        return j!=null && (j.failed || j.cancelled);
    }
    public static String status() {
        Job j = current();
        return (j==null ? "无曲目" : j.state+"  "+j.speed)+"  ·  "+used/1048576+" MiB";
    }
    public static String hardware() { return device+(freeMiB>0 ? "  ·  GPU 可用 "+freeMiB+" MiB" : ""); }
    public static boolean paused() { return paused; }
    public static void pause() { paused = !paused; }
    public static void cancel(boolean clear) {
        Job job = current();
        if (job==null || !clear && job.complete) return;
        job.cancelled = true;
        job.state = clear ? "已请求清理" : "已取消";
        if (clear && job.cache!=null) deletions.add(job.cache);
        job.frames = 0;
        job.complete = false;
    }
    public static void retry() {
        Job j = current();
        if (j!=null && running!=j && !j.complete && (j.failed || j.cancelled)) {
            j.cancelled = j.failed = false;
            j.state = "待处理";
        }
    }
    public static void install() {
        if (!FoliaModelManager.isInstalled(Kind.HTDEMUCS) && !FoliaModelManager.isDownloading(Kind.HTDEMUCS))
            FoliaModelManager.downloadAsync(Kind.HTDEMUCS,(ok,info)->message=ok ? "模型就绪" : "模型下载失败");
        if (!FoliaModelManager.runtimeReady() && !FoliaModelManager.isDownloading(Kind.RUNTIME))
            FoliaModelManager.downloadAsync(Kind.RUNTIME,(ok,info)->message=ok ? "运行组件就绪" : "运行组件下载失败");
    }

    private static void reader() {
        while (sleep(24)) {
            for (Job job : decks) {
                if (!job.live()) { decks.remove(job); continue; }
                if (job.frames==0 || job.failed || job.cancelled || job.cache==null) continue;
                try { job.mixer.fill(job.cache.file,job.frames); }
                catch (IOException e) {
                    if (job.complete) { job.complete=false; job.failed=true; job.state="缓存读取失败"; }
                }
            }
        }
    }
    private static void prefetch() {
        int last = -1, count = -1;
        String upcoming = "";
        while (sleep(800)) {
            Job active = current();
            if (active==null || !StemSync.requested().enabled() || paused || !capable || active.cancelled) continue;
            try {
                int index = CloudMusic.curIdx;
                var list = CloudMusic.playList;
                if (index<0 || list==null || index>=list.size()) continue;
                var songs = new ArrayList<>(list.subList(index,Math.min(index+1+StemSettings.ahead,list.size())));
                String signature = songs.stream().filter(Objects::nonNull).map(Music::getStableKey)
                        .collect(java.util.stream.Collectors.joining("/"));
                if (last==generation && count==StemSettings.ahead && signature.equals(upcoming)) continue;
                upcoming=signature;
                last=generation;
                count=StemSettings.ahead;
                queue.clear();
                index=0;
                for (int i=1;i<=count && last==generation && index+i<songs.size();i++) {
                    Music song = songs.get(index+i);
                    if (song==null || song.getStableKey().equals(active.key)) continue;
                    if (paused || active.cancelled || !StemSync.requested().enabled()) { last=-1; break; }
                    File file = CloudMusic.stemPrefetch(song);
                    if (file!=null && last==generation) queue.add(new Job(null,song,file));
                }
            } catch (Exception e) { message="队列预处理暂不可用"; }
        }
    }
    private static Job pick() {
        if (!StemSync.requested().enabled() || !capable || paused) return null;
        Job active = current();
        if (active==null || active.cancelled || active.failed) return null;
        if (active.pending()) return active;
        for (Job job : decks) if (job.live() && job.pending()) return job;
        return queue.poll();
    }
    private static long prune(Path dir,long reserve) throws IOException {
        Set<Path> pinned = new HashSet<>();
        for (Job j : decks) if (j.live() && j.complete && !j.cancelled && j.cache!=null) pinned.add(j.cache.file);
        long limit = StemSettings.cacheGiB*1073741824L;
        used = StemCache.prune(dir,limit-reserve,pinned);
        return limit-used;
    }
    private static void pipeline() {
        int budget = 0;
        while (sleep(180)) {
            try {
                Files.createDirectories(DIR);
                for (StemCache c; (c=deletions.poll())!=null;) { c.clear(); budget=0; }
                if (budget!=StemSettings.cacheGiB) { prune(DIR,0); budget=StemSettings.cacheGiB; }
                Job j = pick();
                if (j==null) continue;
                if (j.stream!=null && j.stream.pending()) { j.state="等待音频下载"; continue; }
                running = j;
                try { run(j); }
                catch (Exception ex) {
                    j.frames = 0;
                    if (j.cancelled) j.state="已取消";
                    else if (j==current() && StemSync.requested().enabled()) {
                        j.failed = true;
                        j.state = "未同步 · 原声 · "+ex.getClass().getSimpleName();
                    } else if (j!=current() && j.mixer!=null && current()!=null && !current().pending()) j.failed=true;
                    if (j.cache!=null && !j.complete) j.cache.clear();
                } finally {
                    running = null;
                    prune(DIR,0);
                }
            } catch (Exception e) { message = "缓存不可写 · "+e.getClass().getSimpleName(); }
        }
    }
    private static void run(Job j) throws Exception {
        run(j,python,FoliaModelManager.path(Kind.HTDEMUCS).toPath(),DIR);
    }

    static void run(Job j,File executable,Path model,Path dir) throws Exception {
        j.state = "校验缓存";
        var pcm = j.input();
        j.total = pcm.output();
        StemCache cache = new StemCache(dir,pcm.key(j.key),j.total);
        j.cache = cache;
        if (cache.valid()) {
            j.state = "缓存命中";
            j.frames = j.total;
            j.complete = true;
            return;
        }
        if (cache.size>prune(dir,cache.size) || cache.size+268435456L>dir.toFile().getUsableSpace())
            throw new FileSystemException("Stem budget");
        if (!StemCache.MODEL.equals(StemCache.digest(model,0,Files.size(model),"")))
            throw new IOException("HTDemucs checksum");
        Path script = Files.createTempFile(dir,"runner-",".py");
        try (InputStream in = StemEngine.class.getResourceAsStream("/muonium/automix/full_stems.py")) {
            Files.copy(Objects.requireNonNull(in),script,StandardCopyOption.REPLACE_EXISTING);
            j.state = "分轨中";
            String mode = StemSettings.device;
            for (int attempt=0;attempt<2;attempt++) {
                try {
                    infer(j,pcm,cache,executable,model,script,mode);
                    break;
                } catch (IOException failure) {
                    if (mode.equals("CPU") || j.cancelled || running==j && (!StemSync.requested().enabled()
                            || current()!=null && current()!=j && current().pending())) throw failure;
                    j.state = "回退 CPU";
                    j.frames=0;
                    mode="CPU";
                    File builtin = running==j ? FoliaModelManager.pythonExecutable() : null;
                    if (builtin!=null && builtin.isFile()) executable=builtin;
                }
            }
            cache.commit();
            j.complete = true;
            j.state = "已缓存";
        } finally { Files.deleteIfExists(script); }
    }

    private static void infer(Job j,StemCache.Input pcm,StemCache cache,File executable,
                              Path model,Path script,String mode) throws Exception {
            Process p = new ProcessBuilder(executable.getAbsolutePath(),"-I","-u",script.toString(),
                    pcm.path().toString(),""+pcm.offset(),""+pcm.frames(),""+pcm.channels(),""+pcm.rate(),pcm.type(),
                    cache.file.toString(),model.toString(),mode,""+StemSettings.threads,
                    ""+StemSettings.gpuMiB,PAUSE.toString()).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            j.process = p;
            j.heartbeat = System.currentTimeMillis();
            try (BufferedReader reader = p.inputReader()) {
                String line;
                while ((line=reader.readLine())!=null) {
                    String[] args = line.split(" ");
                    if (line.startsWith("DEVICE ")) device=args[1].replace("ExecutionProvider","")+
                            ("0".equals(args[2]) ? "" : " ≤ "+args[2]+" MiB");
                    if (line.startsWith("FREE ")) freeMiB=Integer.parseInt(args[1]);
                    if (line.startsWith("FRAMES ")) {
                        j.heartbeat = System.currentTimeMillis();
                        j.frames=Integer.parseInt(args[1]);
                        j.speed=args[3]+"×";
                    }
                }
                if (p.waitFor()!=0 || j.frames!=j.total || j.cancelled) throw new IOException("Inference failed");
            } finally {
                if (p.isAlive()) p.destroyForcibly();
                j.process = null;
            }
    }
}
