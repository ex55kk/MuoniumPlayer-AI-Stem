package yun.shan.mpsync.room;

import com.google.gson.*;
import java.util.List;

/** Wire v1. Simple accompaniment replaces all three instrument gains. */
public record StemMix(boolean enabled, boolean advanced, int vocal, int drums, int bass, int other, String preset) {
    public static final List<String> PRESETS = List.of("original","light","half","weak","karaoke","vocal",
            "vocalboost","accompanimentboost","custom");
    public static final List<String> GAINS = List.of("vocal","accompaniment","drums","bass","other");
    public static final StemMix OFF = new StemMix(false,false,100,100,100,100,"original");

    public StemMix {
        if (Math.min(Math.min(vocal,drums),Math.min(bass,other)) < 0
                || Math.max(Math.max(vocal,drums),Math.max(bass,other)) > 200
                || (!advanced && (drums != bass || bass != other)) || !PRESETS.contains(preset))
            throw new IllegalArgumentException("分轨参数无效，音量范围为 0–200");
    }

    public int accompaniment() { return (drums + bass + other + 1) / 3; }
    public boolean dry() { return !enabled || vocal == 100 && drums == 100 && bass == 100 && other == 100; }
    public StemMix enable(boolean on) { return new StemMix(on,advanced,vocal,drums,bass,other,preset); }
    public StemMix advanced(boolean on) {
        int a = accompaniment();
        return new StemMix(enabled,on,vocal,on ? drums : a,on ? bass : a,on ? other : a,preset);
    }
    public StemMix gain(String key, int x) {
        boolean group = "accompaniment".equals(key);
        if (!GAINS.contains(key)) throw new IllegalArgumentException("未知音轨");
        return new StemMix(true,!group && (advanced || !key.equals("vocal")),
                key.equals("vocal") ? x : vocal, group || key.equals("drums") ? x : drums,
                group || key.equals("bass") ? x : bass, group || key.equals("other") ? x : other,"custom");
    }
    public static StemMix of(String name) {
        int v = switch (name) {
            case "light" -> 75;
            case "half" -> 50;
            case "weak" -> 25;
            case "karaoke" -> 0;
            case "vocalboost" -> 150;
            case "original","vocal","accompanimentboost" -> 100;
            default -> throw new IllegalArgumentException("未知预设");
        };
        int a = name.equals("vocal") ? 0 : name.equals("accompanimentboost") ? 150 : 100;
        return new StemMix(true,false,v,a,a,a,name);
    }

    public JsonObject json() {
        JsonObject o = new JsonObject();
        o.addProperty("enabled",enabled);
        o.addProperty("advanced",advanced);
        o.addProperty("vocal",vocal);
        o.addProperty("accompaniment",accompaniment());
        o.addProperty("drums",drums);
        o.addProperty("bass",bass);
        o.addProperty("other",other);
        o.addProperty("preset",preset);
        return o;
    }
    public static int number(JsonObject o,String key,int max) {
        JsonElement e = o.get(key);
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()
                || !e.getAsString().matches("[0-9]{1,6}") || e.getAsInt() > max)
            throw new IllegalArgumentException("无效数值");
        return e.getAsInt();
    }
    public static boolean flag(JsonObject o,String key) {
        JsonElement e = o.get(key);
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isBoolean())
            throw new IllegalArgumentException("无效开关");
        return e.getAsBoolean();
    }
    public static StemMix parse(JsonObject o) {
        if (o == null || !o.has("preset") || !o.get("preset").isJsonPrimitive())
            throw new IllegalArgumentException("缺少预设");
        var m = new StemMix(flag(o,"enabled"),flag(o,"advanced"),number(o,"vocal",200),
                number(o,"drums",200),number(o,"bass",200),number(o,"other",200),o.get("preset").getAsString());
        if (m.accompaniment() != number(o,"accompaniment",200)
                || !m.preset.equals("custom") && !of(m.preset).enable(m.enabled).advanced(m.advanced).equals(m))
            throw new IllegalArgumentException("音量与预设不一致");
        return m;
    }
}
