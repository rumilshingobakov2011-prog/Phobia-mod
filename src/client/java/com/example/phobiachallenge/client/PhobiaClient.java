package com.example.phobiachallenge.client;

import com.example.phobiachallenge.PhobiaNet;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

public class PhobiaClient implements ClientModInitializer {
    static KeyBinding menuKey;
    static PhobiaNet.State state;

    @Override
    public void onInitializeClient() {
        HudSettings.load();
        HudElementRegistry.addLast(Identifier.of("phobiachallenge", "hud"), (context, tickCounter) -> {
            var mc = net.minecraft.client.MinecraftClient.getInstance();
            if (state != null && state.hud() == 0 && !mc.options.hudHidden && !(mc.currentScreen instanceof HudEditScreen)) {
                PhobiaHud.draw(context, false);
            }
        });
        menuKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "Меню фобий", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_SHIFT,
                KeyBinding.Category.create(Identifier.of("phobiachallenge", "main"))));

        ClientPlayNetworking.registerGlobalReceiver(PhobiaNet.State.ID, (payload, context) -> state = payload);
        ClientPlayNetworking.registerGlobalReceiver(PhobiaNet.Inspect.ID, (payload, context) -> {
            if (context.client().currentScreen == null || context.client().currentScreen instanceof InspectScreen) {
                context.client().setScreen(new InspectScreen(payload));
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> state = null);

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (menuKey.wasPressed()) {
                if (client.player != null && client.currentScreen == null) {
                    client.setScreen(new PhobiaScreen());
                }
            }
        });
    }
}
