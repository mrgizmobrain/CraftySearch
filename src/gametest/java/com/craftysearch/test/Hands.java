package com.craftysearch.test;

import com.craftysearch.client.gui.PanelProbe.Point;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonInfo;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/**
 * The player's mouse and keyboard, going through the game's own input handlers. The test
 * framework's input leaves Shift, Ctrl and Alt out of its click and key events, which most of
 * the panel's controls need, so clicks and keys are sent from here.
 */
final class Hands {
    static final int LEFT = InputConstants.MOUSE_BUTTON_LEFT;
    static final int RIGHT = InputConstants.MOUSE_BUTTON_RIGHT;
    static final int MIDDLE = InputConstants.MOUSE_BUTTON_MIDDLE;
    static final int NONE = 0;
    static final int SHIFT = InputConstants.MOD_SHIFT;
    static final int CTRL = InputConstants.MOD_CONTROL;

    private final ClientGameTestContext context;

    Hands(ClientGameTestContext context) {
        this.context = context;
    }

    void moveTo(Point point) {
        double[] window = context.computeOnClient(mc -> new double[] {
                point.x() * mc.getWindow().getScreenWidth() / mc.getWindow().getGuiScaledWidth(),
                point.y() * mc.getWindow().getScreenHeight() / mc.getWindow().getGuiScaledHeight()});
        context.getInput().setCursorPos(window[0], window[1]);
    }

    void click(Point point, int button, int modifiers) {
        press(point, button, modifiers);
        release(button, modifiers);
        context.waitTick();
    }

    /** Presses and holds; the next frame has the mouse where it was pressed. */
    void press(Point point, int button, int modifiers) {
        hold(modifiers);
        moveTo(point);
        context.waitTick();
        button(button, modifiers, InputConstants.PRESS);
    }

    void dragTo(Point point) {
        moveTo(point);
        context.waitTick();
    }

    void release(int button, int modifiers) {
        button(button, modifiers, InputConstants.RELEASE);
        letGo(modifiers);
    }

    void scroll(Point point, double amount, int modifiers) {
        hold(modifiers);
        moveTo(point);
        context.waitTick();
        context.getInput().scroll(amount);
        letGo(modifiers);
        context.waitTick();
    }

    void key(Point mouseAt, int key, int modifiers) {
        hold(modifiers);
        moveTo(mouseAt);
        context.waitTick();
        context.runOnClient(mc -> {
            KeyEvent event = new KeyEvent(key, 0, modifiers);
            call(KeyboardHandler.class, "keyPress", mc.keyboardHandler, mc.getWindow().handle(), InputConstants.PRESS, event);
            call(KeyboardHandler.class, "keyPress", mc.keyboardHandler, mc.getWindow().handle(), InputConstants.RELEASE, event);
        });
        letGo(modifiers);
        context.waitTick();
    }

    private void button(int button, int modifiers, int action) {
        context.runOnClient(mc -> call(MouseHandler.class, "onButton", mc.mouseHandler, mc.getWindow().handle(),
                new MouseButtonInfo(button, modifiers), action));
    }

    /** What {@code Minecraft.hasShiftDown} and the like look at. */
    private void hold(int modifiers) {
        if ((modifiers & SHIFT) != 0) context.getInput().holdShift();
        if ((modifiers & CTRL) != 0) context.getInput().holdControl();
    }

    private void letGo(int modifiers) {
        if ((modifiers & SHIFT) != 0) context.getInput().releaseShift();
        if ((modifiers & CTRL) != 0) context.getInput().releaseControl();
    }

    /** The handlers are private in 26.2 and public in 26.3. */
    private static void call(Class<?> type, String name, Object target, Object... args) {
        for (Method method : type.getDeclaredMethods()) {
            if (!method.getName().equals(name) || method.getParameterCount() != args.length) continue;
            try {
                method.setAccessible(true);
                method.invoke(target, args);
                return;
            } catch (InvocationTargetException e) {
                if (e.getCause() instanceof RuntimeException cause) throw cause;
                throw new IllegalStateException(e.getCause());
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
        throw new IllegalStateException("No " + type.getSimpleName() + "." + name);
    }
}
