package com.muoniumplayer.party;

import com.google.gson.*;
import com.muoniumplayer.core.ncm.music.*;
import yun.shan.mpsync.room.StemMix;
import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;

/** The network thread only publishes snapshots. Never seek or restart the decoder on a mix change. */
public final class StemSync {
    private StemSync() {}
    private record Update(JsonObject data,StemMix mix,long at) {}
    private static final Queue<Update> inbox = new ConcurrentLinkedQueue<>();
    private static volatile Update state;
    private static volatile StemMix preview;
    private static volatile long previewUntil;
    private static volatile boolean negotiated;
    private static long sent, reported;

    static void hello(JsonObject msg) {
        negotiated = MpProto.num(msg,"stemProtocol",0)==1;
        StemEngine.start();
    }
    static void reset() {
        state=null;
        inbox.clear();
        preview=null;
        reported=0;
    }
    static void receive(JsonObject msg) {
        if (!negotiated || !matches(msg) || inbox.size()>=32) return;
        try {
            long server = MpProto.num(msg,"serverTime",0);
            long delay = MpProto.num(msg,"effective",0)-server;
            long position = MpProto.num(msg,"pos",0);
            if (MpProto.bool(msg,"playing",false)) {
                long compensated = MpSyncPolicy.compensate(position,server);
                long playhead = MpPartyClient.positionMs();
                delay -= Math.max(compensated-position,Math.max(0,playhead-position));
                if (playhead<position) delay += Math.min(100,position-playhead);
            }
            inbox.offer(new Update(msg,StemMix.parse(msg.getAsJsonObject("mix")),
                    System.currentTimeMillis()+Math.max(0,Math.min(250,delay))));
        } catch (RuntimeException invalid) { /* discard malformed optional extension */ }
    }
    private static boolean matches(JsonObject msg) {
        MpRoom room = MpPartyClient.room();
        MpTrack track = MpPartyClient.currentTrack();
        return room!=null && room.id.equals(MpProto.str(msg,"room",""))
                && (track==null ? 0 : track.entryId)==MpProto.num(msg,"entry",-1)
                && (track==null ? "" : track.key()).equals(MpProto.str(msg,"track",""));
    }
    public static void tick() {
        long now = System.currentTimeMillis();
        for (Update next; (next=inbox.peek())!=null && next.at<=now;) {
            inbox.poll();
            if (matches(next.data) && (state==null || !matches(state.data)
                    || MpProto.num(next.data,"version",0)>MpProto.num(state.data,"version",0))) {
                state=next;
                if (next.mix.equals(preview)) preview=null;
            }
        }
        if (preview!=null && previewUntil<now) preview=null;
        Update s=active();
        if (s==null || now-reported<750) return;
        reported=now;
        JsonObject m = frame(s,"stem_report");
        boolean current = MpPlayback.isPartyMusic(CloudMusic.currentlyPlaying) && StemEngine.isCurrent(CloudMusic.currentlyPlaying);
        m.addProperty("capable",StemEngine.capable);
        m.addProperty("progress",current ? StemEngine.progress() : 0);
        m.addProperty("failed",current && StemEngine.failed());
        m.addProperty("follow",following());
        MpPartyClient.sendQuiet(m);
    }
    private static Update active() {
        Update s=state;
        return s!=null && matches(s.data) ? s : null;
    }
    private static JsonObject frame(Update s,String op) {
        JsonObject m=MpProto.msg(op);
        for (String k : List.of("room","track","entry")) m.add(k,s.data.get(k));
        return m;
    }
    public static String mode() {
        Update s=active();
        return s==null ? "local" : MpProto.str(s.data,"mode","local");
    }
    public static boolean following() {
        return mode().equals("locked") || mode().equals("follow") && StemSettings.follow;
    }
    public static boolean control() {
        Update s=active();
        return s!=null && MpProto.bool(s.data,"control",false);
    }
    public static boolean waiting() {
        Update s=active();
        return s!=null && following() && MpProto.bool(s.data,"waiting",false);
    }
    public static StemMix requested() {
        Update s=state;
        MpRoom room=MpPartyClient.room();
        if (s==null || room==null || !room.id.equals(MpProto.str(s.data,"room",""))) return StemSettings.local;
        String mode=MpProto.str(s.data,"mode","local");
        if ("local".equals(mode) || "follow".equals(mode) && !StemSettings.follow) return StemSettings.local;
        StemMix edit=preview;
        return edit!=null && control() ? edit : s.mix;
    }
    public static StemMix output() {
        Update s=state;
        if (s!=null && !matches(s.data) && "strict".equals(MpProto.str(s.data,"policy","smooth")))
            return StemMix.OFF;
        return waiting() ? StemMix.OFF : requested();
    }
    public static boolean editable() { return !following() || control(); }
    public static void change(StemMix mix,boolean release) {
        Update s=active();
        if (s==null || !following()) {
            StemSettings.local=mix;
            if (release) StemSettings.save();
            return;
        }
        if (!control()) return;
        long now=System.currentTimeMillis();
        preview=mix;
        previewUntil=now+(release ? 1200 : 3000);
        if (!release && now-sent<125) return;
        sent=now;
        JsonObject m=frame(s,"stem_set");
        m.add("mix",mix.json());
        MpPartyClient.sendQuiet(m);
    }
    public static void action(String key,String value) {
        Update s=active();
        if (s==null || !control()) return;
        JsonObject m=frame(s,"stem_action");
        m.addProperty("action",key);
        m.addProperty("value",value);
        MpPartyClient.sendQuiet(m);
    }
    public static String policy() {
        Update s=active();
        return s==null ? "smooth" : MpProto.str(s.data,"policy","smooth");
    }
    public static int timeout() {
        Update s=active();
        return s==null ? 90 : (int)MpProto.num(s.data,"timeout",90);
    }
    public static String summary() {
        Update s=active();
        if (s==null) return MpPartyClient.room()==null ? "未加入房间" : "未协商分轨 · 本地播放";
        return (mode().equals("local") ? "独立" : mode().equals("locked") ? "统一" : "跟随")+
                (control() ? " · 可管理" : " · 成员")+(waiting() ? " · 等待 "+MpProto.num(s.data,"elapsed",0)/1000+"s" : "")
                +(!following() ? " · 个人设置" : !s.mix.enabled() ? " · 已关闭" :
                StemEngine.failed() || !StemEngine.capable || StemEngine.progress()<100 ? " · 分轨未同步" : " · 已就绪");
    }
    public static List<String> members() {
        List<String> users=new ArrayList<>();
        Update s=active();
        if (s==null) return users;
        int supported=0,ready=0,failed=0,working=0;
        JsonArray all=MpProto.arr(s.data,"users");
        if (all==null) return users;
        for (JsonElement e : all) {
            if (!e.isJsonObject()) continue;
            JsonObject o=e.getAsJsonObject();
            int value=(int)MpProto.num(o,"progress",0);
            String status="不支持 / 未报告";
            if (MpProto.bool(o,"capable",false)) {
                supported++;
                if (!MpProto.bool(o,"follow",false)) status="独立";
                else if (MpProto.bool(o,"failed",false)) { failed++; status="失败 · 原声"; }
                else if (value==100) { ready++; status="就绪"; }
                else { if (s.mix.enabled()) working++; status=s.mix.enabled() ? "处理中" : "关闭"; }
            }
            users.add(MpProto.str(o,"name","?")+"   "+status+"   "+value+"%");
        }
        users.add(0,"在线 "+all.size()+"    支持 "+supported+"    就绪 "+ready+"    处理中 "+working+"    失败 "+failed);
        return users;
    }
}
