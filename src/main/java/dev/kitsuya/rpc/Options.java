package dev.kitsuya.rpc;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.util.List;
import java.util.function.*;

final class Options extends Screen {
    private final Screen parent;
    private final Settings s;
    private final Runnable apply;
    private boolean saved = true;
    private int left, top, w;

    Options(Screen parent, Settings settings, Runnable apply) {
        super(Component.literal("Pharazu  /  Rich Presence"));
        this.parent = parent;
        this.s = settings;
        this.apply = apply;
    }

    private static String flag(boolean b) { return b ? "On" : "Off"; }

    private void toggle(int row, String name, Supplier<String> value, Runnable action) {
        int col = row % 2;
        int size = (w-6)/2;
        Supplier<Component> label = () -> Component.literal(name + " · " + value.get());
        addRenderableWidget(Button.builder(label.get(), b -> {
            action.run();
            b.setMessage(label.get());
            changed();
        }).bounds(left + col*(size+6), top+22+row/2*22, size, 20).build());
    }

    private void field(int row, String label, String value, int max, String regex, Consumer<String> setter) {
        int x = left + 94;
        var edit = new EditBox(font, x, top+112+row*21, w-95, 17, Component.literal(label));
        edit.setMaxLength(max);
        edit.setValue(value);
        edit.setFilter(v -> v.matches(regex));
        edit.setResponder(v -> {
            setter.accept(v);
            changed();
        });
        addRenderableWidget(edit);
    }

    private void changed() {
        apply.run();
        saved = s.save();
    }

    @Override protected void init() {
        w = Math.min(width-20, 424);
        left = (width-w)/2;
        top = Math.max(0, (height-238)/2);
        toggle(0,"Presence", () -> flag(s.enabled), () -> s.enabled = !s.enabled);
        toggle(1,"Elapsed time", () -> flag(s.elapsed), () -> s.elapsed = !s.elapsed);
        toggle(2,"Username", () -> flag(s.username), () -> s.username = !s.username);
        toggle(3,"Skin head", () -> flag(s.skin), () -> s.skin = !s.skin);
        toggle(4,"Unique", () -> s.unique.name(), () -> s.unique = s.unique.next());
        toggle(5,"Show EP", () -> flag(s.ep), () -> s.ep = !s.ep);
        toggle(6,"Discord button", () -> flag(s.button), () -> s.button = !s.button);
        field(0,"Rotation (s)",String.valueOf(s.interval),4,"[0-9]*",
                v -> s.interval = v.isEmpty() ? 15 : Math.clamp(Integer.parseInt(v),5,3600));
        field(1,"Large asset",s.large,64,"[a-zA-Z0-9_.-]*",v -> s.large=v);
        field(2,"Fallback head",s.small,64,"[a-zA-Z0-9_.-]*",v -> s.small=v);
        addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose())
                .bounds(left+(w+6)/2,top+88,(w-6)/2,20).build());
    }

    @Override public void onClose() { minecraft.setScreen(parent); }

    @Override public void render(GuiGraphics g, int mx, int my, float delta) {
        super.render(g,mx,my,delta);
        int aqua=0xff64f1dc, pale=0xffc4defb;
        g.drawString(font,title,left,top+6,aqua);
        String status = !saved ? "Save failed" : !s.enabled ? "Disabled" : "Live preview";
        g.drawString(font,status,left+w-font.width(status),top+6,saved ? pale : 0xffffaaaa);
        String[] labels = {"Rotation (5–3600)","Large asset","Fallback head"};
        for(int i=0;i<3;i++) g.drawString(font,labels[i],left,top+116+i*21,pale);
        int y=top+175;
        g.fillGradient(left,y,left+w,y+60,0xff102651,0xff0a1630);
        g.fill(left,y,left+2,y+60,aqua);
        if(!s.ready()) {
            g.drawString(font,"Activity paused",left+9,y+16,pale);
            return;
        }
        var sample = new Progress(1141,List.of("Tuner","Seer"));
        String name=minecraft.getUser().getName();
        int x=left+8;
        if (!s.large.isBlank()) {
            g.blit(net.minecraft.resources.ResourceLocation.parse("pharazurpc:textures/logo.png"),
                    x,y+5,30,30,0,0,128,128,128,128);
            if (s.skin) {
                g.fill(x+17,y+23,x+31,y+37,0xff0a1630);
                PlayerFaceRenderer.draw(g, minecraft.getSkinManager().getInsecureSkin(minecraft.getGameProfile()),
                        x+18,y+24,12);
            }
            x+=34;
        }
        g.drawString(font,"Pharazu",x,y+4,aqua);
        int space=left+w-5-x;
        String line=Activity.state(s,sample,System.currentTimeMillis()/1000,Function.identity());
        g.drawString(font,font.plainSubstrByWidth(Activity.playing(s,name),space),x,y+15,0xffffffff);
        float scale = Math.min(1f, space / (float)Math.max(1,font.width(line)));
        g.pose().pushPose();
        g.pose().translate(x,y+26,0);
        g.pose().scale(scale,scale,1);
        g.drawString(font,line,0,0,pale);
        g.pose().popPose();
        if (s.elapsed) g.drawString(font,"01:24:36 elapsed",x,y+37,pale);
        if (s.button) {
            g.fill(x,y+47,x+space,y+58,0xff234779);
            g.drawCenteredString(font,"Join Discord",x+space/2,y+49,0xffffffff);
        }
    }
}


