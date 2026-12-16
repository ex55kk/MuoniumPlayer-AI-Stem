package com.muoniumplayer.core.screens.ncm;

import com.muoniumplayer.compat.lwjgl2.Mouse;
import com.muoniumplayer.core.ncm.music.StemEngine;
import com.muoniumplayer.core.ncm.music.StemSettings;
import com.muoniumplayer.party.StemSync;
import yun.shan.mpsync.room.StemMix;
import java.util.*;
import java.util.function.Function;
import static com.muoniumplayer.core.screens.ncm.SPlayerStyle.*;

/** Uses the same animated modal, typography and hit coordinates as the speed dialog. */
public final class StemOverlay extends SPlayerDialog {
    private record Hit(double x,double y,double w,double h,Runnable action) {}
    private final List<Hit> hits = new ArrayList<>();
    private double left,width,row,mx,my,rail,span;
    private int tab,page;
    private float opacity;
    private String drag;
    private boolean confirmGpu;
    public static Function<String,String> translate = key -> key;

    public static String label(String key) { return translate.apply("muonium.stem."+key); }
    public StemOverlay() { super(510); StemEngine.start(); }
    @Override protected void build() { closeIcon(this::requestClose); }
    @Override protected double measureHeight() { return px(446); }
    private double y(double line) { return dialogY()+row*(line+.5); }
    private void textLine(String value,double line) {
        text(textSm(false),value,left,y(line),width,a(onSurface(),.92,opacity));
    }
    private void button(int column,int count,double line,String title,boolean active,Runnable run) {
        double gap=px(6), w=(width+gap)/count-gap, x=left+column*(w+gap), h=row*.82;
        boolean hover=mx>=x && mx<=x+w && Math.abs(my-y(line))<=h/2;
        fill(x,y(line)-h/2,w,h,px(7),a(active ? primary() : onSurface(),(active?.19:.065)+(hover?.075:0),opacity));
        textCentered(textSm(active),title,x,y(line),w,a(active ? primary() : onSurface(),1,opacity));
        hits.add(new Hit(x,y(line)-h/2,w,h,run));
    }
    private void slider(int line,String key,int value) {
        double cy=y(line), r=px(6);
        text(textSm(false),label(key),left,cy,rail-left,a(onSurface(),1,opacity));
        textCentered(textSm(true),value+"%",rail+span+px(7),cy,px(54),a(primary(),1,opacity));
        fill(rail,cy-px(2),span,px(4),px(2),a(onSurface(),.13,opacity));
        double amount=span*value/200d;
        fill(rail,cy-px(2),amount,px(4),px(2),a(primary(),1,opacity));
        fill(rail+amount-r,cy-r,2*r,2*r,r,a(primary(),1,opacity));
        if (StemSync.editable()) hits.add(new Hit(rail-r,cy-row*.45,span+2*r,row*.9,()->{
            drag=key;
            adjust(false);
        }));
    }
    private void adjust(boolean end) {
        if (drag==null) return;
        int pct=(int)Math.round(200*Math.min(1,Math.max(0,(mx-rail)/span)));
        StemSync.change(StemSync.requested().gain(drag,pct),end);
        if (end) drag=null;
    }
    @Override public void onMouseClickReceived(double mouseX,double mouseY,int button) {
        mx=mouseX-getX();
        my=mouseY-getY();
        if (!isDismissing() && button==0) {
            for (Hit h:hits) if (mx>=h.x && mx<=h.x+h.w && my>=h.y && my<=h.y+h.h) {
                h.action.run();
                return;
            }
        }
        super.onMouseClickReceived(mouseX,mouseY,button);
    }
    @Override protected void onCloseRequested() { adjust(true); }
    @Override public void onRender(double mouseX,double mouseY) {
        mx=mouseX-getX();
        my=mouseY-getY();
        if (drag!=null) adjust(!Mouse.isButtonDown(0));
        super.onRender(mouseX,mouseY);
    }
    @Override protected void renderDialog(long now,float alpha) {
        opacity=alpha;
        hits.clear();
        left=dialogX()+INSET;
        width=dialogWidth()-2*INSET;
        row=dialogHeight()/12;
        rail=left+px(64);
        span=Math.max(1,width-px(130));
        text(textLg(),label("title"),left,y(.16),width-px(35),a(onSurface(),1,alpha));
        button(0,3,1.25,label("mix"),tab==0,()->tab=0);
        button(1,3,1.25,label("engine"),tab==1,()->tab=1);
        button(2,3,1.25,label("room"),tab==2,()->tab=2);
        switch (tab) {
            case 0 -> mix();
            case 1 -> engine();
            case 2 -> room();
        }
        int progress=StemEngine.progress();
        textLine(StemEngine.status()+"   ·   "+progress+"%",9.55);
        fill(left,y(10.12),width,px(4),px(2),a(onSurface(),.12,alpha));
        fill(left,y(10.12),width*progress/100,px(4),px(2),a(primary(),1,alpha));
        text(textXs(false),StemSync.summary()+"    "+StemEngine.hardware(),left,y(10.94),width,a(onSurfaceVariant(),1,alpha));
    }
    private void mix() {
        StemMix m=StemSync.requested();
        boolean edit=StemSync.editable();
        button(0,2,2.35,label(m.enabled()?"on":"off"),m.enabled(),()->{
            if (edit) StemSync.change(m.enable(!m.enabled()),true);
        });
        button(1,2,2.35,label(m.advanced()?"advanced":"simple"),m.advanced(),()->{
            if (edit) StemSync.change(m.advanced(!m.advanced()),true);
        });
        slider(3,"vocal",m.vocal());
        if (m.advanced()) {
            slider(4,"drums",m.drums());
            slider(5,"bass",m.bass());
            slider(6,"other",m.other());
        } else {
            slider(4,"accompaniment",m.accompaniment());
            textLine(label("hint"),5.4);
        }
        if (!edit) {
            textLine(label("readonly"),7.35);
            button(0,1,8.45,label("room"),true,()->tab=2);
            return;
        }
        button(0,3,7.25,"‹",false,()->preset(m,-1));
        button(1,3,7.25,label(m.preset().equals("vocal") ? "solo" : m.preset()),true,()->preset(m,1));
        button(2,3,7.25,"›",false,()->preset(m,1));
        button(0,2,8.35,label("save"),false,()->{
            StemSettings.custom=new StemMix(true,m.advanced(),m.vocal(),m.drums(),m.bass(),m.other(),"custom");
            StemSettings.save();
            StemSync.change(StemSettings.custom,true);
        });
        button(1,2,8.35,label("reset"),false,()->StemSync.change(StemMix.OFF,true));
    }
    private void preset(StemMix m,int direction) {
        List<String> choices=StemMix.PRESETS;
        String next=choices.get(Math.floorMod(choices.indexOf(m.preset())+direction,choices.size()));
        StemSync.change(next.equals("custom") ? StemSettings.custom : StemMix.of(next),true);
    }
    private void engine() {
        textLine(StemEngine.models,2.35);
        button(0,3,3.35,label("install"),true,StemEngine::install);
        button(1,3,3.35,label(confirmGpu?"confirmGpu":"gpu"),confirmGpu,()->{
            if (confirmGpu) com.muoniumplayer.core.ncm.music.StemGpuInstaller.install();
            confirmGpu=!confirmGpu;
        });
        button(2,3,3.35,label("retry"),false,StemEngine::retry);
        button(0,3,4.4,StemSettings.device,true,()->{
            StemSettings.device=switch(StemSettings.device){case "AUTO"->"CUDA";case "CUDA"->"CPU";default->"AUTO";};
            StemSettings.save();
        });
        button(1,3,4.4,"CPU × "+StemSettings.threads,false,()->{
            StemSettings.threads=StemSettings.threads%16+1; StemSettings.save();
        });
        button(2,3,4.4,StemSettings.gpuMiB+" MiB",false,()->{
            StemSettings.gpuMiB=StemSettings.gpuMiB>=8192 ? 512 : StemSettings.gpuMiB*2; StemSettings.save();
        });
        button(0,2,5.45,label("ahead")+" "+StemSettings.ahead,false,()->{
            StemSettings.ahead=(StemSettings.ahead+1)%9; StemSettings.save();
        });
        button(1,2,5.45,label("limit")+" "+StemSettings.cacheGiB+" GiB",false,()->{
            StemSettings.cacheGiB=StemSettings.cacheGiB>=64 ? 1 : StemSettings.cacheGiB*2; StemSettings.save();
        });
        button(0,3,6.5,label(StemEngine.paused()?"resume":"pause"),false,StemEngine::pause);
        button(1,3,6.5,label("cancel"),false,()->StemEngine.cancel(false));
        button(2,3,6.5,label("clear"),false,()->StemEngine.cancel(true));
        textLine(label(confirmGpu?"gpuNotice":"nextJob"),7.5);
        String message = StemEngine.message;
        textLine(message.startsWith("gpu.") ? label(message) : message,8.45);
    }
    private void room() {
        boolean locked=StemSync.mode().equals("locked");
        button(0,2,2.35,label(locked?"locked":StemSettings.follow?"following":"personal"),StemSync.following(),()->{
            if (!locked) { StemSettings.follow=!StemSettings.follow; StemSettings.save(); }
        });
        button(1,2,2.35,label("mode."+StemSync.mode()),StemSync.control(),()->StemSync.action("mode",
                switch (StemSync.mode()){case "local"->"follow";case "follow"->"locked";default->"local";}));
        button(0,3,3.4,label(StemSync.policy()),false,()->StemSync.action("policy",StemSync.policy().equals("strict")?"smooth":"strict"));
        button(1,3,3.4,StemSync.timeout()+" s",false,()->StemSync.action("timeout",""+(StemSync.timeout()>=300?30:StemSync.timeout()+30)));
        button(2,3,3.4,label("skip"),false,()->StemSync.action("skip",""));
        List<String> lines=StemSync.members();
        if (lines.isEmpty()) { textLine(StemSync.summary(),5); return; }
        textLine(lines.get(0),4.45);
        int pages=Math.max(1,(lines.size()+2)/4);
        page=Math.min(page,pages-1);
        for(int i=0;i<4 && page*4+i+1<lines.size();i++) textLine(lines.get(page*4+i+1),5.26+i*.78);
        button(0,2,8.55,"‹  "+(page+1)+" / "+pages,false,()->page=Math.floorMod(page-1,pages));
        button(1,2,8.55,"›",false,()->page=(page+1)%pages);
    }
}
