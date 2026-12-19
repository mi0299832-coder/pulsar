package com.example.pulsar;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.joml.Matrix3x2fStack;
import org.lwjgl.glfw.GLFW;

public class PulsarClient implements ClientModInitializer {

    // ===== Значения по умолчанию =====
    private static boolean enabled   = true;
    private static boolean nightOnly = false;
    private static Color   color     = Color.BLUE;
    private static double  speed     = 40.0;  // градусов в секунду (вращение лучей)
    private static double  sizeScale = 0.35;  // размер относительно высоты экрана
    private static double  azimuth   = 0.0;   // куда смотреть чтобы увидеть пульсар (градусы)
    private static double  elevation = 40.0;  // высота над горизонтом (градусы)
    // =================================

    enum Color {
        BLUE(0x2F6BFF), WHITE(0xCFE4FF), PURPLE(0xB04CFF);
        final int rgb;
        Color(int rgb) { this.rgb = rgb; }
    }

    private static final Identifier BEAM = Identifier.of("pulsar", "textures/gui/beam.png");
    private static final Identifier GLOW = Identifier.of("pulsar", "textures/gui/glow.png");

    private static KeyBinding kToggle, kColor, kNight;
    private static KeyBinding kSpeedDown, kSpeedUp, kSizeDown, kSizeUp;
    private static KeyBinding kAzLeft, kAzRight, kElUp, kElDown;

    private static KeyBinding.Category category;

    @Override
    public void onInitializeClient() {
        category = KeyBinding.Category.create(Identifier.of("pulsar", "main"));

        kToggle    = key("toggle",     GLFW.GLFW_KEY_G);
        kColor     = key("color",      GLFW.GLFW_KEY_H);
        kNight     = key("night",      GLFW.GLFW_KEY_N);
        kSpeedDown = key("speed_down", GLFW.GLFW_KEY_Z);
        kSpeedUp   = key("speed_up",   GLFW.GLFW_KEY_X);
        kSizeDown  = key("size_down",  GLFW.GLFW_KEY_C);
        kSizeUp    = key("size_up",    GLFW.GLFW_KEY_V);
        kAzLeft    = key("az_left",    GLFW.GLFW_KEY_LEFT);
        kAzRight   = key("az_right",   GLFW.GLFW_KEY_RIGHT);
        kElUp      = key("el_up",      GLFW.GLFW_KEY_UP);
        kElDown    = key("el_down",    GLFW.GLFW_KEY_DOWN);

        ClientTickEvents.END_CLIENT_TICK.register(PulsarClient::onTick);
        HudElementRegistry.attachElementBefore(
                VanillaHudElements.CHAT, Identifier.of("pulsar", "overlay"), PulsarClient::render);
    }

    private static KeyBinding key(String name, int code) {
        return KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.pulsar." + name, InputUtil.Type.KEYSYM, code, category));
    }

    private static void msg(MinecraftClient mc, String s) {
        if (mc.player != null) mc.player.sendMessage(Text.literal(s), true);
    }

    private static void onTick(MinecraftClient mc) {
        if (mc.player == null || mc.world == null) return;

        while (kToggle.wasPressed()) { enabled = !enabled; msg(mc, "Pulsar: " + (enabled ? "ON" : "OFF")); }
        while (kColor.wasPressed())  { color = Color.values()[(color.ordinal() + 1) % Color.values().length]; msg(mc, "Pulsar color: " + color); }
        while (kNight.wasPressed())  { nightOnly = !nightOnly; msg(mc, "Pulsar night only: " + (nightOnly ? "ON" : "OFF")); }

        // кнопки, которые можно удерживать
        if (kSpeedDown.isPressed()) speed = Math.max(-360, speed - 1.0);
        if (kSpeedUp.isPressed())   speed = Math.min(360, speed + 1.0);
        if (kSizeDown.isPressed())  sizeScale = Math.max(0.05, sizeScale - 0.005);
        if (kSizeUp.isPressed())    sizeScale = Math.min(1.2, sizeScale + 0.005);
        if (kAzLeft.isPressed())    azimuth = (azimuth - 1.5 + 360) % 360;
        if (kAzRight.isPressed())   azimuth = (azimuth + 1.5) % 360;
        if (kElUp.isPressed())      elevation = Math.min(90, elevation + 1.0);
        if (kElDown.isPressed())    elevation = Math.max(-5, elevation - 1.0);
    }

    private static boolean isNight(MinecraftClient mc) {
        long t = mc.world.getTimeOfDay() % 24000L;
        return t >= 12500 && t <= 23500;
    }

    private static int argb(double alpha, int rgb) {
        int a = (int) Math.round(Math.max(0, Math.min(1, alpha)) * 255);
        return (a << 24) | (rgb & 0xFFFFFF);
    }

    private static void render(DrawContext ctx, RenderTickCounter tick) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (!enabled || mc.world == null || mc.player == null) return;
        if (nightOnly && !isNight(mc)) return;

        // --- где пульсар находится на экране ---
        Camera cam = mc.gameRenderer.getCamera();
        double yaw = Math.toRadians(cam.getYaw());
        double pitch = Math.toRadians(cam.getPitch());
        double cy = Math.cos(yaw), sy = Math.sin(yaw), cp = Math.cos(pitch), sp = Math.sin(pitch);

        double fx = -sy * cp, fy = -sp, fz = cy * cp;      // вперёд
        double rx = -cy,      ry = 0,   rz = -sy;          // вправо
        double ux = ry * fz - rz * fy;                     // вверх = right x forward
        double uy = rz * fx - rx * fz;
        double uz = rx * fy - ry * fx;

        double az = Math.toRadians(azimuth), el = Math.toRadians(elevation);
        double dx = -Math.sin(az) * Math.cos(el), dy = Math.sin(el), dz = Math.cos(az) * Math.cos(el);

        double zc = dx * fx + dy * fy + dz * fz;
        if (zc < 0.05) return;                              // пульсар за спиной
        double xc = dx * rx + dy * ry + dz * rz;
        double yc = dx * ux + dy * uy + dz * uz;

        int W = ctx.getScaledWindowWidth(), H = ctx.getScaledWindowHeight();
        double fov = Math.toRadians(mc.options.getFov().getValue());
        double th = Math.tan(fov / 2.0);
        double sx = W / 2.0 + (xc / zc) / th * (H / 2.0);
        double sY = H / 2.0 - (yc / zc) / th * (H / 2.0);
        if (Math.abs(sx - W / 2.0) > W * 2 || Math.abs(sY - H / 2.0) > H * 2) return;

        // --- анимация ---
        double time = System.nanoTime() / 1.0e9;
        float pulse = (float) (0.82 + 0.18 * Math.sin(time * 3.0));
        float rot = (float) Math.toRadians((time * speed) % 360.0);
        int rgb = color.rgb;
        float size = (float) (H * sizeScale);

        Matrix3x2fStack m = ctx.getMatrices();
        m.pushMatrix();
        m.translate((float) sx, (float) sY);

        glow(ctx, size * 1.1f, argb(0.55 * pulse, rgb));             // широкое гало

        // два главных луча, вращаются
        m.pushMatrix();
        m.rotate(rot);
        float bl = size * 2.2f, bh = bl * 0.28f;
        beam(ctx, bl, bh, argb(0.95 * pulse, rgb));
        m.rotate((float) Math.PI);
        beam(ctx, bl, bh, argb(0.95 * pulse, rgb));
        m.popMatrix();

        // слабые короткие лучи, вращаются в обратную сторону
        m.pushMatrix();
        m.rotate(-rot * 0.6f + 0.6f);
        beam(ctx, bl * 0.45f, bh * 0.45f, argb(0.45 * pulse, rgb));
        m.rotate((float) Math.PI);
        beam(ctx, bl * 0.45f, bh * 0.45f, argb(0.45 * pulse, rgb));
        m.popMatrix();

        glow(ctx, size * 0.28f, argb(1.0, rgb));                     // цветное ядро
        glow(ctx, size * 0.14f, argb(1.0, 0xFFFFFF));                // белая точка

        m.popMatrix();
    }

    private static void beam(DrawContext ctx, float len, float h, int color) {
        ctx.drawTexture(RenderPipelines.GUI_TEXTURED, BEAM,
                0, Math.round(-h / 2f), 0f, 0f,
                Math.round(len), Math.round(h), 512, 128, 512, 128, color);
    }

    private static void glow(DrawContext ctx, float s, int color) {
        int i = Math.round(s);
        ctx.drawTexture(RenderPipelines.GUI_TEXTURED, GLOW,
                -i / 2, -i / 2, 0f, 0f, i, i, 256, 256, 256, 256, color);
    }
}
