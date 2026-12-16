package yun.shan.mpsync.room;

import com.google.gson.*;
import yun.shan.mpsync.config.MpConfig;
import yun.shan.mpsync.net.Net;
import yun.shan.mpsync.net.Proto;
import java.util.*;

/** All mutations and sends run on RoomManager's engine thread. Never carries URLs or audio. */
public final class StemRoom {
    public static final List<String> MODES = List.of("follow","locked","local");
    public static final List<String> POLICIES = List.of("smooth","strict");
    private final Room room;
    private final MpConfig cfg;
    private final Map<UUID,Report> reports = new HashMap<>();
    private record Report(boolean capable,boolean follow,int progress,boolean failed,long at) {}
    private StemMix mix;
    private String mode, policy, track = "";
    private int timeout;
    private long version, entry, start, lastSend, lastChange;
    private boolean waiting, dirty = true;
    private boolean ownsPause;
    private long resumeAt;

    /** Hold only a fresh start. Never interrupt an existing crossfade or a manual pause. */
    boolean holdNewTrack(long blendMillis) {
        ownsPause = false;
        resumeAt = 0;
        entry = -1;
        updateTrack(System.currentTimeMillis());
        ownsPause = allowed() && waiting && blendMillis == 0;
        return ownsPause;
    }
    void manualPause() { ownsPause = false; }
    void manualResume() { ownsPause = false; waiting = false; dirty = true; }
    private StemMix pending;
    private UUID writer;

    StemRoom(Room room, MpConfig cfg) {
        this.room = room;
        this.cfg = cfg;
        reset();
    }
    private static int gain(int x) { return Math.max(0,Math.min(200,x)); }
    private void reset() {
        mode = MODES.contains(String.valueOf(cfg.stemMode)) ? cfg.stemMode : "follow";
        policy = "strict".equals(cfg.stemPolicy) ? "strict" : "smooth";
        timeout = Math.max(5,Math.min(600,cfg.stemTimeoutSeconds));
        int a = gain(cfg.stemAccompaniment);
        mix = new StemMix(false,cfg.stemAdvanced,gain(cfg.stemVocal),
                cfg.stemAdvanced ? gain(cfg.stemDrums) : a,cfg.stemAdvanced ? gain(cfg.stemBass) : a,
                cfg.stemAdvanced ? gain(cfg.stemOther) : a,"custom");
    }
    private boolean allowed() { return room.channel() ? cfg.stemChannel : cfg.stemRooms; }
    private boolean permission(UUID id, String key) {
        return Net.platform() != null && Net.platform().stemPermission(id,key);
    }
    boolean controls(UUID id) {
        if (!allowed() || !room.has(id) || !room.member(id).online) return false;
        if (room.serverAdmin(id) || permission(id,"admin")) return true;
        if (room.channel()) return cfg.stemPublicControl || permission(id,"channel");
        return room.controls(id) && (cfg.stemPlayerRooms || permission(id,"create"));
    }
    private void authorize(UUID id) {
        if (!controls(id)) throw new IllegalArgumentException("没有房间分轨管理权限或服务器已禁用分轨同步");
    }
    void forget(UUID id) {
        reports.remove(id);
        if (id.equals(writer)) pending = null;
        dirty = true;
    }
    private void gate(long now) {
        waiting = entry != 0 && mix.enabled() && policy.equals("strict") && !mode.equals("local");
        start = now;
        dirty = true;
    }
    private void apply(StemMix next,long now) {
        if (next.enabled() != mix.enabled()) {
            reports.clear();
            mix = next;
            gate(now);
        } else mix = next;
        lastChange = now;
        dirty = true;
    }
    private void updateTrack(long now) {
        QueueEntry e = room.current();
        long n = e == null ? 0 : e.entryId;
        String key = e == null ? "" : e.track.key();
        if (n != entry || !key.equals(track)) {
            pending = null;
            ownsPause = false;
            reports.clear();
            entry = n;
            track = key;
            gate(now);
        }
    }
    void receive(UUID id,JsonObject m,long now) {
        if (!allowed() || !room.id.equals(Proto.str(m,"room","")) || !room.has(id) || !room.member(id).online) return;
        updateTrack(now);
        if (Proto.num(m,"entry",-1) != entry || !track.equals(Proto.str(m,"track",""))) return;
        if ("stem_action".equals(Proto.str(m,"op",""))) {
            authorize(id);
            String action = Proto.str(m,"action","");
            if (!List.of("skip","mode","policy","timeout").contains(action))
                throw new IllegalArgumentException("无效分轨操作");
            command(id,action.equals("skip") ? new String[]{"stem","skip"}
                    : new String[]{"stem",action,Proto.str(m,"value","")});
        } else if ("stem_report".equals(Proto.str(m,"op",""))) {
            Report old = reports.get(id);
            if (old != null && now-old.at < 300) return;
            reports.put(id,new Report(StemMix.flag(m,"capable"),StemMix.flag(m,"follow"),
                    StemMix.number(m,"progress",100),StemMix.flag(m,"failed"),now));
            dirty = true;
        } else {
            authorize(id);
            if (mode.equals("local")) throw new IllegalArgumentException("独立模式请在本地调整");
            pending = StemMix.parse(Proto.obj(m,"mix"));
            writer = id;
        }
    }

    void tick(Set<UUID> peers,long now) {
        if (!allowed()) return;
        updateTrack(now);
        int interval = 1000 / Math.max(1,Math.min(20,cfg.stemUpdatesPerSecond));
        if (pending != null && now-lastChange >= interval) {
            if (controls(writer)) apply(pending,now);
            pending = null;
        }
        if (ownsPause && !waiting && resumeAt>0 && now>=resumeAt) {
            ownsPause = false;
            room.resume();
            dirty = true;
        }
        if (now-lastSend < interval || !dirty && now-lastSend < 1000) return;
        reports.keySet().removeIf(id -> !room.has(id) || !peers.contains(id));
        boolean ready = true;
        JsonArray users = new JsonArray();
        for (Member member : room.members()) {
            if (!member.online) continue;
            UUID id = member.uuid;
            Report r = reports.get(id);
            boolean supports = peers.contains(id);
            boolean capable = supports && r != null && r.capable;
            boolean follow = mode.equals("locked") || mode.equals("follow") && (r == null || r.follow);
            if (supports && follow && (r == null || capable && !r.failed && r.progress < 100)) ready = false;
            JsonObject user = new JsonObject();
            user.addProperty("name",member.name);
            user.addProperty("capable",capable);
            user.addProperty("follow",follow);
            user.addProperty("progress",r == null ? 0 : r.progress);
            user.addProperty("failed",r != null && r.failed);
            users.add(user);
        }
        if (waiting && (ready || now-start >= timeout*1000L)) waiting = false;
        if (ownsPause && (waiting || resumeAt==0)) resumeAt = waiting ? 0 : now+120;
        JsonObject out = Proto.msg("stem_state");
        out.addProperty("room",room.id);
        out.addProperty("version",++version);
        out.addProperty("serverTime",now);
        out.addProperty("effective",now+120);
        out.addProperty("pos",room.positionMs());
        out.addProperty("playing",room.isPlaying());
        out.addProperty("track",track);
        out.addProperty("entry",entry);
        out.addProperty("mode",mode);
        out.addProperty("policy",policy);
        out.addProperty("timeout",timeout);
        out.addProperty("waiting",waiting);
        out.addProperty("elapsed",waiting ? now-start : 0);
        out.add("mix",mix.json());
        out.add("users",users);
        for (Member member : room.members()) {
            if (!member.online || !peers.contains(member.uuid)) continue;
            out.addProperty("control",controls(member.uuid));
            Net.send(member.uuid,out);
        }
        lastSend = now;
        dirty = false;
    }

    public static List<String> suggest(String[] args) {
        if (args.length == 2) return List.of("on","off","vocal","accompaniment","drums","bass","other",
                "preset","mode","policy","timeout","skip","reset","info","status");
        if (args.length != 3) return List.of();
        return switch (args[1]) {
            case "preset" -> StemMix.PRESETS.subList(0,8);
            case "mode" -> MODES;
            case "policy" -> POLICIES;
            case "timeout" -> List.of("30","60","120","300");
            default -> StemMix.GAINS.contains(args[1]) ? List.of("0","25","50","75","100","150","200") : List.of();
        };
    }

    List<String> command(UUID id,String[] args) {
        if (!allowed()) return List.of("服务器已禁用本房间分轨同步");
        String key = args.length < 2 ? "info" : args[1].toLowerCase(Locale.ROOT);
        String val = args.length == 3 ? args[2].toLowerCase(Locale.ROOT) : "";
        boolean needs = StemMix.GAINS.contains(key) || List.of("mode","preset","timeout","policy").contains(key);
        if (args.length > 1 && args.length != (needs ? 3 : 2)) return List.of("用法错误，使用 /mp stem 后按 Tab 查看参数");
        if (key.equals("status")) {
            List<String> lines = new ArrayList<>();
            for (Member m : room.members()) {
                Report r = reports.get(m.uuid);
                lines.add(m.name+" · "+(!m.online ? "离线" : r == null || !r.capable ? "未就绪或不支持"
                        : r.failed ? "失败，播放原声" : r.progress+"%"+(r.follow ? "" : "（独立）")));
            }
            return lines;
        }
        if (!key.equals("info")) {
            authorize(id);
            long now = System.currentTimeMillis();
            StemMix next = pending != null && controls(writer) ? pending : mix;
            switch (key) {
                case "on","off" -> next = next.enable(key.equals("on"));
                case "preset" -> next = StemMix.of(val);
                case "reset" -> { reset(); next = mix; gate(now); }
                case "skip" -> waiting = false;
                case "mode" -> {
                    if (!MODES.contains(val)) throw new IllegalArgumentException("模式可选 local、follow、locked");
                    mode = val;
                    gate(now);
                }
                case "policy" -> {
                    if (!POLICIES.contains(val)) throw new IllegalArgumentException("策略可选 smooth、strict");
                    policy = val;
                    gate(now);
                }
                case "timeout" -> {
                    if (!val.matches("[0-9]{1,3}") || Integer.parseInt(val)<5 || Integer.parseInt(val)>600)
                        throw new IllegalArgumentException("等待时间应为 5–600 秒");
                    timeout = Integer.parseInt(val);
                }
                default -> {
                    if (!StemMix.GAINS.contains(key) || !val.matches("[0-9]{1,3}"))
                        throw new IllegalArgumentException("请使用有效音轨和 0–200 的整数");
                    next = next.gain(key,Integer.parseInt(val));
                }
            }
            pending = null;
            apply(next,now);
        }
        return List.of("AI 分轨 "+(mix.enabled() ? "开" : "关")+" · "+mode+" · "+policy+" "+timeout+"秒"
                +(waiting ? "（等待中）" : "")+" · "+mix.preset()+" · 人声 "+mix.vocal()+"% 伴奏 "+mix.accompaniment()
                +"% 鼓 "+mix.drums()+"% 贝斯 "+mix.bass()+"% 其他 "+mix.other()+"%");
    }
}
