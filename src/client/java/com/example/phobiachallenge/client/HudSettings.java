package com.example.phobiachallenge.client;

import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** Личные настройки каждого игрока: цвета, место и размер шкалы. */
final class HudSettings {
    static int nameColor = 0xFFFFFF, descColor = 0xFFD166, background = 150;
    static float posX = 1f, posY = 0.4f, scale = 1f;

    private static Path file() { return FabricLoader.getInstance().getConfigDir().resolve("phobia-client.properties"); }

    static void load() {
        if (!Files.exists(file())) return;
        Properties p = new Properties();
        try (var in = Files.newInputStream(file())) {
            p.load(in);
            nameColor = Integer.parseInt(p.getProperty("nameColor", "16777215"));
            descColor = Integer.parseInt(p.getProperty("descColor", "16765286"));
            background = Integer.parseInt(p.getProperty("background", "150"));
            posX = Float.parseFloat(p.getProperty("posX", "1"));
            posY = Float.parseFloat(p.getProperty("posY", "0.4"));
            scale = Float.parseFloat(p.getProperty("scale", "1"));
        } catch (IOException | NumberFormatException e) {
            e.printStackTrace();
        }
    }

    static void save() {
        Properties p = new Properties();
        p.setProperty("nameColor", String.valueOf(nameColor));
        p.setProperty("descColor", String.valueOf(descColor));
        p.setProperty("background", String.valueOf(background));
        p.setProperty("posX", String.valueOf(posX));
        p.setProperty("posY", String.valueOf(posY));
        p.setProperty("scale", String.valueOf(scale));
        try (var out = Files.newOutputStream(file())) {
            p.store(out, "Phobia HUD");
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}
