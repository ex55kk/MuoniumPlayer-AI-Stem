package com.muoniumplayer.core.ncm.music;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import yun.shan.mpsync.room.StemMix;
import repackage.processing.sound.VocalMaterialSample;
import repackage.com.jsyn.data.FloatSample;

class StemAudioTest {
    @TempDir Path dir;
    final int frames=10000;
    StemMixer mixer;
    Path file;

    @BeforeEach void prepare() throws Exception {
        file=dir.resolve("test.pcm");
        var data=ByteBuffer.allocate(frames*32).order(ByteOrder.LITTLE_ENDIAN);
        for(int i=0;i<frames;i++) {
            for(float gain : new float[]{.04f,.08f,.16f,.32f}) data.putFloat(gain).putFloat(-gain);
        }
        Files.write(file,data.array());
        mixer=new StemMixer(44100,2);
        mixer.fill(file,frames);
    }
    double read(StemMix m) {
        mixer.target(m);
        double result=0;
        for(int f=0;f<2500;f++) result=mixer.mix(f*2,.65,1);
        return result;
    }
    @Test void realWorkerThroughJavaAndCacheReuse() throws Exception {
        String python=System.getenv("STEM_TEST_PYTHON"), model=System.getenv("STEM_TEST_MODEL");
        Assumptions.assumeTrue(python!=null && model!=null);
        int length=48000*6;
        ByteBuffer wav=ByteBuffer.allocate(length*8+44).order(ByteOrder.LITTLE_ENDIAN);
        wav.putInt(0x46464952).putInt(length*8+36).putInt(0x45564157).putInt(0x20746d66)
                .putInt(16).putShort((short)3).putShort((short)2).putInt(48000).putInt(384000)
                .putShort((short)8).putShort((short)32).putInt(0x61746164).putInt(length*8);
        for (int i=0;i<length;i++) {
            float sample=(float)(.2*Math.sin(i*Math.PI*440/48000));
            wav.putFloat(sample).putFloat(.9f*sample);
        }
        var song=Files.write(dir.resolve("song.wav"),wav.array()).toFile();
        var first=new StemEngine.Job(null,null,song);
        StemEngine.run(first,new java.io.File(python),Path.of(model),dir);
        assertTrue(first.complete && first.frames==6*44100);
        assertTrue(first.cache.valid());
        var second=new StemEngine.Job(null,null,song);
        StemEngine.run(second,dir.resolve("no-python").toFile(),dir.resolve("no-model"),dir);
        assertEquals("缓存命中",second.state);
        assertEquals(first.frames,second.frames);
        var deck=new StemMixer(48000,2);
        deck.fill(second.cache.file,second.frames);
        deck.target(StemMix.of("karaoke"));
        double energy=0;
        for(int i=5000;i<30000;i++) energy+=Math.abs(deck.mix(i,0,1));
        assertTrue(energy>100);
    }
    @Test void dryAndPresets() {
        assertEquals(.65,read(StemMix.OFF),0);
        assertEquals(.28,read(StemMix.of("karaoke")),1e-6);
        assertEquals(.32,read(StemMix.of("vocal")),1e-6);
        assertEquals(.44,read(StemMix.of("half")),1e-6);
        assertEquals(.65,read(StemMix.of("original")),0);
        assertEquals(.74,read(StemMix.of("accompanimentboost")),1e-6);
        for(String p : StemMix.PRESETS.subList(0,8)) assertEquals(StemMix.of(p),StemMix.parse(StemMix.of(p).json()));
    }
    @Test void independentGainsAndSingleGroupMultiplier() {
        assertEquals(.56,read(StemMix.OFF.gain("drums",0)),1e-6);
        assertEquals(.52,read(StemMix.OFF.gain("bass",0)),1e-6);
        assertEquals(.44,read(StemMix.OFF.gain("other",0)),1e-6);
        assertEquals(.46,read(StemMix.OFF.gain("accompaniment",50).advanced(true)),1e-6);
        assertEquals(.28,read(StemMix.OFF.gain("vocal",0)),1e-6);
        assertTrue(read(new StemMix(true,true,200,200,200,200,"custom"))<=1);
    }
    @Test void smoothAndNoFileOrInferenceOnSlider() throws Exception {
        Files.delete(file);
        double prev=.65;
        for(int i=0;i<5000;i++) {
            if(i%50==0) mixer.target(StemMix.OFF.gain("vocal",(i/50)%201));
            double value=mixer.mix(i*2,.65,1);
            assertTrue(Math.abs(value-prev)<.002);
            prev=value;
        }
        assertFalse(Files.exists(file));
        assertFalse(Arrays.stream(StemMixer.class.getDeclaredFields()).anyMatch(f->f.getType()==Process.class));
    }
    @Test void automixDuckDoesNotSubtractVocalsTwice() throws Exception {
        var raw=new FloatSample();
        raw.allocate(frames,2);
        raw.setFrameRate(44100);
        var deck=new VocalMaterialSample(raw);
        float[] vocal=new float[frames];
        Arrays.fill(vocal,.32f);
        assertTrue(deck.attach(vocal,0,44100,1));
        deck.stems.fill(file,frames);
        deck.setLevel(0);
        deck.stems.target(StemMix.of("karaoke"));
        for(int i=0;i<3000;i++) deck.readDouble(i);
        assertEquals(.28,deck.readDouble(3000),1e-6);
        assertEquals(-.28,deck.readDouble(3001),1e-6);
        deck.stems.target(StemMix.of("vocal"));
        for(int i=3002;i<6000;i++) deck.readDouble(i);
        assertEquals(0,deck.readDouble(6000),1e-6);
        deck.setLevel(1);
        assertEquals(.32,deck.readDouble(6000),1e-6);
    }
    @Test void incompleteCorruptAndEvictedCache() throws Exception {
        var input=new StemCache.Input(file,0,frames,2,44100,"f4");
        String key=input.key("a:1");
        assertNotEquals(key,input.key("a:2"));
        var c=new StemCache(dir,key,frames);
        Files.copy(file,c.file);
        assertFalse(c.valid());
        Files.copy(file,c.file);
        c.commit();
        assertTrue(c.valid());
        Files.write(c.file,new byte[]{99},StandardOpenOption.WRITE);
        assertFalse(c.valid());
        Files.copy(file,c.file);
        c.commit();
        assertTrue(StemCache.prune(dir,0,Set.of(c.file))>0);
        assertEquals(0,StemCache.prune(dir,0,Set.of()));
        assertFalse(Files.exists(c.marker));
    }
}
