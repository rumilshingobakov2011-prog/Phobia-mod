package com.example.phobiachallenge;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

import java.util.List;

/** Пакеты между меню (клиент) и сервером. */
public final class PhobiaNet {
    public static final int STACK = 0, REPLACE = 1, SIDEBAR = 2, BOSSBAR = 3, ACTIONBAR = 4,
            MINUS10 = 5, MINUS1 = 6, PLUS1 = 7, PLUS10 = 8, ADD = 9, CLEAR = 10,
            INT_MINUS60 = 11, INT_MINUS30 = 12, INT_PLUS30 = 13, INT_PLUS60 = 14;

    public record Action(int id) implements CustomPayload {
        public static final CustomPayload.Id<Action> ID = new CustomPayload.Id<>(Identifier.of("phobiachallenge", "action"));
        public static final PacketCodec<RegistryByteBuf, Action> CODEC =
                PacketCodec.tuple(PacketCodecs.VAR_INT, Action::id, Action::new);

        @Override
        public CustomPayload.Id<? extends CustomPayload> getId() { return ID; }
    }

    public record State(int mode, int hud, int panicSec, int timerSec, int intervalSec, String changedBy, List<String> phobias) implements CustomPayload {
        public static final CustomPayload.Id<State> ID = new CustomPayload.Id<>(Identifier.of("phobiachallenge", "state"));
        public static final PacketCodec<RegistryByteBuf, State> CODEC = PacketCodec.tuple(
                PacketCodecs.VAR_INT, State::mode,
                PacketCodecs.VAR_INT, State::hud,
                PacketCodecs.VAR_INT, State::panicSec,
                PacketCodecs.VAR_INT, State::timerSec,
                PacketCodecs.VAR_INT, State::intervalSec,
                PacketCodecs.STRING, State::changedBy,
                PacketCodecs.STRING.collect(PacketCodecs.toList()), State::phobias,
                State::new);

        @Override
        public CustomPayload.Id<? extends CustomPayload> getId() { return ID; }
    }

    public record Inspect(String player, List<String> phobias) implements CustomPayload {
        public static final CustomPayload.Id<Inspect> ID = new CustomPayload.Id<>(Identifier.of("phobiachallenge", "inspect"));
        public static final PacketCodec<RegistryByteBuf, Inspect> CODEC = PacketCodec.tuple(
                PacketCodecs.STRING, Inspect::player,
                PacketCodecs.STRING.collect(PacketCodecs.toList()), Inspect::phobias,
                Inspect::new);

        @Override
        public CustomPayload.Id<? extends CustomPayload> getId() { return ID; }
    }

    public static void register() {
        PayloadTypeRegistry.playS2C().register(Inspect.ID, Inspect.CODEC);
        PayloadTypeRegistry.playC2S().register(Action.ID, Action.CODEC);
        PayloadTypeRegistry.playS2C().register(State.ID, State.CODEC);
    }
}
