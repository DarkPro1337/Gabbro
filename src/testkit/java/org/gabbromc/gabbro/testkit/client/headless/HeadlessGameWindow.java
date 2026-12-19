package org.gabbromc.gabbro.testkit.client.headless;

import net.minecraft.client.Minecraft;
import net.minecraft.client.render.window.CursorShape;
import net.minecraft.client.render.window.GameWindow;

/**
 * Window stand-in for the headless TestKit backend. It never creates a GLFW
 * window, OpenGL context, or native input device. {@link #update()} keeps the
 * same 30 FPS cadence that the graphical client applies while rendering.
 */
public final class HeadlessGameWindow implements GameWindow {
    private static final long FRAME_NANOS = 1_000_000_000L / HeadlessMode.FPS_LIMIT;

    private boolean closeRequested;
    private CursorShape cursor = CursorShape.ARROW;
    private long nextFrameNanos = System.nanoTime();

    @Override
    public void init(Minecraft minecraft, int width, int height) {
        closeRequested = false;
        nextFrameNanos = System.nanoTime();
    }

    @Override
    public void toggleFullscreen() {
    }

    @Override
    public void updateWindowState() {
    }

    @Override
    public int getFrequency() {
        return 60;
    }

    @Override
    public void update() {
        long now = System.nanoTime();
        long remaining = nextFrameNanos - now;
        if (remaining > 0L) {
            try {
                Thread.sleep(remaining / 1_000_000L, (int) (remaining % 1_000_000L));
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
        }
        nextFrameNanos = Math.max(nextFrameNanos + FRAME_NANOS, System.nanoTime());
    }

    @Override
    public boolean shouldClose() {
        return closeRequested;
    }

    @Override
    public int getWidthScreenCoords() {
        return HeadlessMode.WIDTH;
    }

    @Override
    public int getHeightScreenCoords() {
        return HeadlessMode.HEIGHT;
    }

    @Override
    public int getWidthPixels() {
        return HeadlessMode.WIDTH;
    }

    @Override
    public int getHeightPixels() {
        return HeadlessMode.HEIGHT;
    }

    @Override
    public boolean isFocused() {
        return true;
    }

    @Override
    public boolean wasResized() {
        return false;
    }

    @Override
    public void setVsync(boolean enabled) {
    }

    @Override
    public void setCursorShape(CursorShape shape) {
        if (shape != null) {
            cursor = shape;
        }
    }

    @Override
    public void setWindowSize(int width, int height) {
    }

    @Override
    public CursorShape getCursorShape() {
        return cursor;
    }

    @Override
    public long getHandle() {
        return 1L;
    }

    @Override
    public void free() {
        closeRequested = true;
    }
}
