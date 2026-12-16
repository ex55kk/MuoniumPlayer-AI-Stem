package com.muoniumplayer.core.ncm.music;

import yun.shan.mpsync.room.StemMix;
import java.io.*;
import java.nio.*;
import java.nio.file.Path;

/** Deck-local, source-frame indexed, before WSOLA. Only fill() touches disk. */
public final class StemMixer {
    private static final int BLOCK = 16384;
    private record Block(long index,float[] data) {}
    private volatile Block[] blocks = new Block[0];
    private volatile int requested;
    private volatile StemMix target = StemMix.OFF;
    private int last = -1;
    private double wet, d = 1, b = 1, o = 1, v = 1;
    private final double scale, step;
    private final int channels;
    private Path source;
    private int loaded = -1;

    public StemMixer(double rate,int channels) {
        scale = 44100d/rate;
        step = 1.0 / (.025 * rate);
        this.channels = channels;
    }
    public void target(StemMix value) { target = value; }

    void fill(Path file,int frames) throws IOException {
        int idx = requested/BLOCK;
        if (!file.equals(source) || frames < loaded) {
            source = file;
            blocks = new Block[0];
        }
        if (frames <= requested || frames == loaded && blocks.length > 0 && blocks[0].index == Math.max(0,idx-1)) return;
        int first = Math.max(0,idx-1), end = Math.min(idx+4,(frames+BLOCK-1)/BLOCK);
        Block[] next = new Block[end-first];
        try (var in = new RandomAccessFile(file.toFile(),"r")) {
            for (int i=first;i<end;i++) {
                int count = Math.min(BLOCK,frames-i*BLOCK)*8;
                for (Block old : blocks) {
                    if (old.index==i && old.data.length==count) next[i-first]=old;
                }
                if (next[i-first]!=null) continue;
                byte[] bytes = new byte[count*4];
                in.seek((long)i*BLOCK*32);
                in.readFully(bytes);
                float[] data = new float[count];
                ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(data);
                next[i-first] = new Block(i,data);
            }
        }
        blocks = next;
        loaded = frames;
    }
    private double smooth(double x,double t) { return x + Math.max(-step,Math.min(step,t-x)); }

    public boolean bypass() { return wet == 0 && target.dry(); }

    public double mix(int index,double automixDry,double vocalLevel) {
        if (index < 0) return automixDry;
        int frame = index/channels;
        double mapped = frame*scale;
        int at = (int)mapped;
        if (requested != at) requested = at;
        StemMix goal = target;
        if (wet == 0 && goal.dry()) return automixDry;
        Block[] snapshot = blocks;
        int j = snapshot.length == 0 ? -1 : at/BLOCK-(int)snapshot[0].index;
        int offset = (at%BLOCK)*8;
        if (j<0 || j>=snapshot.length || offset>=snapshot[j].data.length) {
            wet = 0;
            return automixDry;
        }
        float[] data = snapshot[j].data;
        int channel = channels == 1 ? 0 : index%channels;
        if (frame!=last) {
            last = frame;
            wet = smooth(wet,goal.dry() ? 0 : 1);
            d = smooth(d,goal.drums()*.01);
            b = smooth(b,goal.bass()*.01);
            o = smooth(o,goal.other()*.01);
            v = smooth(v,goal.vocal()*.01);
        }
        double value = sum(data,offset+channel,vocalLevel);
        double phase = mapped-at;
        if (phase>0) {
            if (offset+8<data.length) value += phase*(sum(data,offset+8+channel,vocalLevel)-value);
            else if (j+1<snapshot.length) value += phase*(sum(snapshot[j+1].data,channel,vocalLevel)-value);
        }
        if (!Double.isFinite(value)) return automixDry;
        if (Math.abs(value)>.96) value = Math.copySign(.96+.04*Math.tanh((Math.abs(value)-.96)/.04),value);
        // Fade out at a progressive write frontier before dry fallback.
        int remaining = (snapshot.length-j-1)*BLOCK + snapshot[snapshot.length-1].data.length/8 - at%BLOCK;
        double blend = wet*Math.min(1,remaining/512d);
        return automixDry+(value-automixDry)*blend;
    }
    private double sum(float[] x,int i,double level) {
        return d*x[i]+b*x[i+2]+o*x[i+4]+v*level*x[i+6];
    }
}
