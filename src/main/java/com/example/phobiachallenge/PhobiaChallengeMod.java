package com.example.phobiachallenge;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LightningEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.boss.BossBar;
import net.minecraft.entity.boss.ServerBossBar;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.*;
import net.minecraft.entity.passive.*;
import net.minecraft.item.BowItem;
import net.minecraft.item.CrossbowItem;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.network.packet.s2c.play.EntityVelocityUpdateS2CPacket;
import net.minecraft.network.packet.s2c.play.ScoreboardDisplayS2CPacket;
import net.minecraft.network.packet.s2c.play.ScoreboardObjectiveUpdateS2CPacket;
import net.minecraft.network.packet.s2c.play.ScoreboardScoreResetS2CPacket;
import net.minecraft.network.packet.s2c.play.ScoreboardScoreUpdateS2CPacket;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.ScoreboardCriterion;
import net.minecraft.scoreboard.ScoreboardDisplaySlot;
import net.minecraft.scoreboard.ScoreboardObjective;
import net.minecraft.scoreboard.number.BlankNumberFormat;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.world.World;
import net.minecraft.world.biome.BiomeKeys;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.util.WorldSavePath;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.network.packet.s2c.play.PlaySoundS2CPacket;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.sound.SoundEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.function.Predicate;

/**
 * Мод на 105 настоящих научных фобий для Minecraft 1.21.11 (Fabric, Yarn 1.21.11+build.4)
 * Синхронный таймер и настройки для всех игроков, но У КАЖДОГО СВОИ СЛУЧАЙНЫЕ ФОБИИ!
 */
public class PhobiaChallengeMod implements ModInitializer {

    public static final String MOD_ID = "phobiachallenge";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    // Константы времени (20 тиков = 1 секунда)
    private static final int PHOBIA_INTERVAL_TICKS = 10 * 60 * 20; // 10 минут (12 000 тиков)
    private static final int TRIGGER_CHECK_INTERVAL = 5;           // Проверка триггеров раз в 5 тиков для оптимизации TPS
    private static final int MIN_PANIC_SECONDS = 1;                // Минимум 1 секунда
    private static final int MAX_PANIC_SECONDS = 120;              // Максимум 2 минуты (120 секунд)
    private static final String PRIVATE_SIDEBAR_OBJ = "phobia_priv_hud";

    private static final List<PhobiaEntry> ALL_PHOBIAS = new ArrayList<>();
    private static final Map<String, Set<String>> INCOMPATIBLE_PHOBIAS = new HashMap<>();
    private static final Random RANDOM = new Random();

    // Глобальный синхронный таймер, этап и настройки сервера
    private static int globalTickCounter = 0;
    private static int globalIntervalTicks = PHOBIA_INTERVAL_TICKS;
    private static int globalNextPhobiaTimer = PHOBIA_INTERVAL_TICKS;
    private static int globalTargetPhobiaCount = 1;
    private static int globalMaxPanicTicks = 30 * 20; // По умолчанию 30 сек
    private static PhobiaMode globalMode = PhobiaMode.STACKING;
    private static HudPosition globalHudPosition = HudPosition.SIDEBAR;

    // Индивидуальные фобии, координаты и прогресс паники каждого игрока
    private static final Map<UUID, PlayerPhobiaState> PLAYER_STATES = new HashMap<>();

    // Dummy-объект скорборда только для формирования S2C-пакетов без записи в мир сервера
    private static final Scoreboard DUMMY_SCOREBOARD = new Scoreboard();
    private static final ScoreboardObjective DUMMY_OBJECTIVE = DUMMY_SCOREBOARD.addObjective(
            PRIVATE_SIDEBAR_OBJ,
            ScoreboardCriterion.DUMMY,
            Text.literal("☠ ВАШИ ФОБИИ ☠").formatted(Formatting.DARK_RED, Formatting.BOLD),
            ScoreboardCriterion.RenderType.INTEGER,
            true,
            BlankNumberFormat.INSTANCE
    );

    public enum PhobiaMode {
        STACKING("Накопление"),
        REPLACE("Замена");

        public final String displayName;
        PhobiaMode(String displayName) { this.displayName = displayName; }
    }

    public enum HudPosition {
        SIDEBAR("Справа (Sidebar)"),
        BOSSBAR("Сверху (BossBar)"),
        ACTIONBAR("Снизу (ActionBar)");

        public final String displayName;
        HudPosition(String displayName) { this.displayName = displayName; }
    }

    public enum PunishmentType {
        INSTANT_DEATH("Мгновенная смерть"),
        EXPLOSION("Взрыв"),
        MEGA_EXPLOSION("Мощный взрыв"),
        LIGHTNING("Удар молнии"),
        WITHER_PANIC("Смертельное иссушение"),
        LEVITATION_TRAP("Полёт в стратосферу"),
        LAUNCH_UP("Подбрасывание в небо");

        public final String displayName;
        PunishmentType(String displayName) { this.displayName = displayName; }
    }

    public record PhobiaEntry(
            int id,
            String name,
            String shortHint,
            String description,
            Predicate<ServerPlayerEntity> trigger
    ) {}

    private static class PlayerPhobiaState {
        final List<PhobiaEntry> activePhobias = new ArrayList<>();
        final Map<Integer, Integer> panicTicksByPhobiaId = new HashMap<>();
        final ServerBossBar bossBar;

        // Трекинг реального горизонтального смещения игрока между интервалами проверки
        double lastCheckX;
        double lastCheckZ;
        double lastHorizontalDistSq = 0.0;
        boolean hasLastCheckPos = false;

        // Кеш отправленных строк приватного сайдбара, чтобы корректно удалять старые
        final Set<String> sentSidebarEntries = new HashSet<>();
        boolean sidebarInitialized = false;

        PlayerPhobiaState(ServerPlayerEntity player) {
            List<Integer> saved = SAVED.remove(player.getUuid());
            if (saved != null) {
                for (int id : saved) activePhobias.add(ALL_PHOBIAS.get(id - 1));
            }
            this.bossBar = new ServerBossBar(
                    Text.literal("Шкала паники"),
                    BossBar.Color.RED,
                    BossBar.Style.PROGRESS
            );
            this.bossBar.addPlayer(player);
            this.bossBar.setVisible(false);
            this.lastCheckX = player.getX();
            this.lastCheckZ = player.getZ();
            this.hasLastCheckPos = true;
        }
    }

    @Override
    public void onInitialize() {
        registerIncompatiblePairs();
        registerAllPhobias();
        PhobiaNet.register();
        UseEntityCallback.EVENT.register((user, world, hand, entity, hit) -> {
            if (hand == Hand.MAIN_HAND && !user.isSpectator()
                    && user instanceof ServerPlayerEntity viewer && entity instanceof ServerPlayerEntity target) {
                showPhobias(viewer, target);
            }
            return ActionResult.PASS;
        });
        ServerPlayNetworking.registerGlobalReceiver(PhobiaNet.Action.ID, (payload, context) ->
                handleAction(context.server(), context.player(), payload.id()));
        ServerLifecycleEvents.SERVER_STARTED.register(this::load);
        ServerLifecycleEvents.SERVER_STOPPING.register(this::save);

        // Сброс статического состояния при остановке сервера / выходе из одиночного мира
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> resetGlobalState());

        // При входе игрока синхронизируем количество его фобий с текущим этапом мира
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayerEntity player = handler.player;
            PlayerPhobiaState state = PLAYER_STATES.computeIfAbsent(player.getUuid(), uuid -> new PlayerPhobiaState(player));
            state.bossBar.clearPlayers();
            state.bossBar.addPlayer(player);
            state.lastCheckX = player.getX();
            state.lastCheckZ = player.getZ();
            state.hasLastCheckPos = true;
            state.sidebarInitialized = false;
            state.sentSidebarEntries.clear();

            if (globalMode == PhobiaMode.REPLACE) {
                if (state.activePhobias.isEmpty() && globalTargetPhobiaCount > 0) {
                    assignRandomPhobiaToPlayer(player, state, false);
                }
            } else {
                int safetyGuard = 0;
                while (state.activePhobias.size() < globalTargetPhobiaCount && safetyGuard < ALL_PHOBIAS.size()) {
                    assignRandomPhobiaToPlayer(player, state, false);
                    safetyGuard++;
                }
            }

            player.sendMessage(Text.literal("☠ [Фобии] Вы подключились к синхронному челленджу! Ваших фобий: ")
                    .formatted(Formatting.GOLD)
                    .append(Text.literal(String.valueOf(state.activePhobias.size())).formatted(Formatting.RED, Formatting.BOLD)), false);
            player.sendMessage(Text.literal("Таймер общий, но страхи у каждого свои! Меню: правый Shift или /phobia")
                    .formatted(Formatting.GRAY), false);
        });

        // Перепривязываем BossBar и сбрасываем инициализацию Sidebar при респавне игрока после смерти
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
            PlayerPhobiaState state = PLAYER_STATES.get(newPlayer.getUuid());
            if (state != null) {
                state.bossBar.removePlayer(oldPlayer);
                state.bossBar.addPlayer(newPlayer);
                state.panicTicksByPhobiaId.clear();
                state.lastCheckX = newPlayer.getX();
                state.lastCheckZ = newPlayer.getZ();
                state.hasLastCheckPos = true;
            }
        });

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            PlayerPhobiaState state = PLAYER_STATES.get(handler.player.getUuid());
            if (state != null) {
                state.bossBar.clearPlayers();
                state.sidebarInitialized = false;
                state.sentSidebarEntries.clear();
            }
        });

        // Главный серверный тик
        ServerTickEvents.END_SERVER_TICK.register(this::onServerTick);

        // Регистрация команд управления
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            dispatcher.register(CommandManager.literal("phobia")
                    .executes(ctx -> {
                        sendMainMenu(ctx.getSource().getPlayerOrThrow());
                        return 1;
                    })
                    .then(CommandManager.literal("menu").executes(ctx -> {
                        sendMainMenu(ctx.getSource().getPlayerOrThrow());
                        return 1;
                    }))
                    .then(CommandManager.literal("list")
                            .executes(ctx -> {
                                sendPhobiaCatalog(ctx.getSource().getPlayerOrThrow(), 1);
                                return 1;
                            })
                            .then(CommandManager.argument("page", IntegerArgumentType.integer(1, 11))
                                    .executes(ctx -> {
                                        int page = IntegerArgumentType.getInteger(ctx, "page");
                                        sendPhobiaCatalog(ctx.getSource().getPlayerOrThrow(), page);
                                        return 1;
                                    })))
                    // Админские подкоманды (только для операторов с уровнем прав 3 — ADMINS_CHECK)
                    .then(CommandManager.literal("time")
                            .then(CommandManager.argument("seconds", IntegerArgumentType.integer(MIN_PANIC_SECONDS, MAX_PANIC_SECONDS))
                                    .executes(ctx -> {
                                        int sec = IntegerArgumentType.getInteger(ctx, "seconds");
                                        setGlobalPanicSeconds(ctx.getSource().getServer(), ctx.getSource().getPlayer(), sec, false);
                                        return 1;
                                    }))
                            .then(CommandManager.literal("slider")
                                    .then(CommandManager.argument("seconds", IntegerArgumentType.integer(MIN_PANIC_SECONDS, MAX_PANIC_SECONDS))
                                            .executes(ctx -> {
                                                int sec = IntegerArgumentType.getInteger(ctx, "seconds");
                                                setGlobalPanicSeconds(ctx.getSource().getServer(), ctx.getSource().getPlayer(), sec, true);
                                                return 1;
                                            }))))
                    .then(CommandManager.literal("mode")
                            .then(CommandManager.literal("stack").executes(ctx -> {
                                setGlobalMode(ctx.getSource().getServer(), ctx.getSource().getPlayer(), PhobiaMode.STACKING);
                                return 1;
                            }))
                            .then(CommandManager.literal("replace").executes(ctx -> {
                                setGlobalMode(ctx.getSource().getServer(), ctx.getSource().getPlayer(), PhobiaMode.REPLACE);
                                return 1;
                            })))
                    .then(CommandManager.literal("hud")
                            .then(CommandManager.literal("sidebar").executes(ctx -> {
                                setGlobalHud(ctx.getSource().getServer(), ctx.getSource().getPlayer(), HudPosition.SIDEBAR);
                                return 1;
                            }))
                            .then(CommandManager.literal("bossbar").executes(ctx -> {
                                setGlobalHud(ctx.getSource().getServer(), ctx.getSource().getPlayer(), HudPosition.BOSSBAR);
                                return 1;
                            }))
                            .then(CommandManager.literal("actionbar").executes(ctx -> {
                                setGlobalHud(ctx.getSource().getServer(), ctx.getSource().getPlayer(), HudPosition.ACTIONBAR);
                                return 1;
                            })))
                    .then(CommandManager.literal("add")
                            .executes(ctx -> {
                                triggerNextWaveForAll(ctx.getSource().getServer());
                                return 1;
                            }))
                    .then(CommandManager.literal("clear")
                            .executes(ctx -> {
                                clearAllPhobiasForAll(ctx.getSource().getServer());
                                return 1;
                            }))
            );
        });
    }

    // ==================== МЕНЮ: ДЕЙСТВИЯ И СИНХРОНИЗАЦИЯ ====================

    private static final Map<UUID, List<Integer>> SAVED = new HashMap<>();
    private static String changedBy = "";

    private void handleAction(MinecraftServer server, ServerPlayerEntity player, int action) {
        switch (action) {
            case PhobiaNet.STACK -> setGlobalMode(server, null, PhobiaMode.STACKING);
            case PhobiaNet.REPLACE -> setGlobalMode(server, null, PhobiaMode.REPLACE);
            case PhobiaNet.SIDEBAR -> globalHudPosition = HudPosition.SIDEBAR;
            case PhobiaNet.BOSSBAR -> globalHudPosition = HudPosition.BOSSBAR;
            case PhobiaNet.ACTIONBAR -> globalHudPosition = HudPosition.ACTIONBAR;
            case PhobiaNet.MINUS10 -> changeSeconds(-10);
            case PhobiaNet.MINUS1 -> changeSeconds(-1);
            case PhobiaNet.PLUS1 -> changeSeconds(1);
            case PhobiaNet.PLUS10 -> changeSeconds(10);
            case PhobiaNet.ADD -> triggerNextWaveForAll(server);
            case PhobiaNet.CLEAR -> clearAllPhobiasForAll(server);
            case PhobiaNet.INT_MINUS60 -> changeInterval(-60);
            case PhobiaNet.INT_MINUS30 -> changeInterval(-30);
            case PhobiaNet.INT_PLUS30 -> changeInterval(30);
            case PhobiaNet.INT_PLUS60 -> changeInterval(60);
            default -> { return; }
        }
        changedBy = player.getName().getString();
        syncMenus(server);
    }

    private void announceToOthers(ServerPlayerEntity owner, PhobiaEntry phobia) {
        Text message = Text.literal("☠ " + owner.getName().getString() + " получает фобию: " + phobia.name() + " (" + phobia.shortHint() + ")")
                .styled(style -> style.withColor(Formatting.GOLD)
                        .withHoverEvent(new HoverEvent.ShowText(Text.literal(phobia.description()))));
        for (ServerPlayerEntity p : ((ServerWorld) owner.getEntityWorld()).getServer().getPlayerManager().getPlayerList()) {
            if (p != owner) p.sendMessage(message, false);
        }
        owner.sendMessage(message, false);
    }

    private void showPhobias(ServerPlayerEntity viewer, ServerPlayerEntity target) {
        if (!ServerPlayNetworking.canSend(viewer, PhobiaNet.Inspect.ID)) return;
        PlayerPhobiaState state = PLAYER_STATES.get(target.getUuid());
        List<String> entries = state == null ? List.of() : state.activePhobias.stream()
                .map(ph -> ph.name() + "\t" + ph.shortHint() + "\t" + ph.description()).toList();
        ServerPlayNetworking.send(viewer, new PhobiaNet.Inspect(target.getName().getString(), entries));
    }

    /** Звук только для одного игрока. */
    private static void playSoundTo(ServerPlayerEntity p, SoundEvent sound, float volume, float pitch) {
        p.networkHandler.sendPacket(new PlaySoundS2CPacket(RegistryEntry.of(sound), SoundCategory.MASTER,
                p.getX(), p.getY(), p.getZ(), volume, pitch, 0L));
    }

    /** Как часто выдаётся новая фобия: от 30 секунд до 60 минут. Отсчёт начинается заново. */
    private void changeInterval(int delta) {
        int sec = Math.max(30, Math.min(3600, globalIntervalTicks / 20 + delta));
        globalIntervalTicks = sec * 20;
        globalNextPhobiaTimer = globalIntervalTicks;
    }

    private void changeSeconds(int delta) {
        int sec = Math.max(MIN_PANIC_SECONDS, Math.min(MAX_PANIC_SECONDS, globalMaxPanicTicks / 20 + delta));
        globalMaxPanicTicks = sec * 20;
        for (PlayerPhobiaState state : PLAYER_STATES.values()) {
            state.panicTicksByPhobiaId.replaceAll((id, ticks) -> Math.min(ticks, globalMaxPanicTicks - 1));
        }
    }

    private void syncMenus(MinecraftServer server) {
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            if (!ServerPlayNetworking.canSend(p, PhobiaNet.State.ID)) continue;
            PlayerPhobiaState state = PLAYER_STATES.get(p.getUuid());
            List<String> names = state == null ? List.of() : state.activePhobias.stream()
                    .map(ph -> ph.name() + "\t" + ph.shortHint() + "\t" + ph.description() + "\t"
                            + Math.min(100, state.panicTicksByPhobiaId.getOrDefault(ph.id(), 0) * 100 / globalMaxPanicTicks)).toList();
            ServerPlayNetworking.send(p, new PhobiaNet.State(globalMode.ordinal(), globalHudPosition.ordinal(),
                    globalMaxPanicTicks / 20, globalNextPhobiaTimer / 20, globalIntervalTicks / 20, changedBy, names));
        }
    }

    // ==================== СОХРАНЕНИЕ В ПАПКЕ МИРА ====================

    private void save(MinecraftServer server) {
        Properties data = new Properties();
        data.setProperty("mode", globalMode.name());
        data.setProperty("hud", globalHudPosition.name());
        data.setProperty("panic", String.valueOf(globalMaxPanicTicks));
        data.setProperty("timer", String.valueOf(globalNextPhobiaTimer));
        data.setProperty("interval", String.valueOf(globalIntervalTicks));
        data.setProperty("count", String.valueOf(globalTargetPhobiaCount));
        Map<UUID, List<Integer>> all = new HashMap<>(SAVED);
        PLAYER_STATES.forEach((uuid, state) -> all.put(uuid, state.activePhobias.stream().map(PhobiaEntry::id).toList()));
        all.forEach((uuid, ids) -> data.setProperty("player." + uuid,
                String.join(",", ids.stream().map(String::valueOf).toList())));
        Path file = server.getSavePath(WorldSavePath.ROOT).resolve("phobia.properties");
        try (var out = Files.newOutputStream(file)) {
            data.store(out, "Phobia Challenge");
        } catch (IOException e) {
            LOGGER.error("Не удалось сохранить фобии", e);
        }
    }

    private void load(MinecraftServer server) {
        Path file = server.getSavePath(WorldSavePath.ROOT).resolve("phobia.properties");
        if (!Files.exists(file)) return;
        Properties data = new Properties();
        try (var in = Files.newInputStream(file)) {
            data.load(in);
            globalMode = PhobiaMode.valueOf(data.getProperty("mode"));
            globalHudPosition = HudPosition.valueOf(data.getProperty("hud"));
            globalMaxPanicTicks = Integer.parseInt(data.getProperty("panic"));
            globalNextPhobiaTimer = Integer.parseInt(data.getProperty("timer"));
            globalIntervalTicks = Integer.parseInt(data.getProperty("interval", String.valueOf(PHOBIA_INTERVAL_TICKS)));
            globalTargetPhobiaCount = Integer.parseInt(data.getProperty("count"));
            for (String key : data.stringPropertyNames()) {
                if (!key.startsWith("player.")) continue;
                List<Integer> ids = new ArrayList<>();
                for (String id : data.getProperty(key).split(",")) {
                    if (!id.isEmpty()) ids.add(Integer.parseInt(id));
                }
                SAVED.put(UUID.fromString(key.substring(7)), ids);
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.error("Не удалось загрузить фобии", e);
        }
    }

    private static void resetGlobalState() {
        globalTickCounter = 0;
        globalIntervalTicks = PHOBIA_INTERVAL_TICKS;
        globalNextPhobiaTimer = PHOBIA_INTERVAL_TICKS;
        globalTargetPhobiaCount = 1;
        globalMaxPanicTicks = 30 * 20;
        globalMode = PhobiaMode.STACKING;
        globalHudPosition = HudPosition.SIDEBAR;
        PLAYER_STATES.clear();
        SAVED.clear();
        changedBy = "";
    }

    private void onServerTick(MinecraftServer server) {
        List<ServerPlayerEntity> players = server.getPlayerManager().getPlayerList();
        if (players.isEmpty()) return;

        globalTickCounter++;
        if (globalTickCounter % 10 == 0) syncMenus(server);

        // Общий синхронный таймер на 10 минут для всех игроков
        globalNextPhobiaTimer--;
        if (globalNextPhobiaTimer <= 0) {
            globalNextPhobiaTimer = globalIntervalTicks;
            triggerNextWaveForAll(server);
        }

        // Проверяем тяжёлые триггеры фобий раз в 5 тиков для экономии TPS
        boolean isTriggerCheckTick = (globalTickCounter % TRIGGER_CHECK_INTERVAL == 0);

        for (ServerPlayerEntity player : players) {
            if (!player.isAlive()) continue;

            PlayerPhobiaState state = PLAYER_STATES.computeIfAbsent(player.getUuid(), uuid -> new PlayerPhobiaState(player));
            if (state.activePhobias.isEmpty() && globalTargetPhobiaCount > 0) {
                assignRandomPhobiaToPlayer(player, state, false);
            }

            if (player.isSpectator() || player.isCreative()) {
                updatePlayerHud(player, state, null, 0);
                continue;
            }

            if (isTriggerCheckTick) {
                // Вычисляем реальное горизонтальное смещение игрока за интервал проверки (5 тиков)
                if (state.hasLastCheckPos) {
                    double dx = player.getX() - state.lastCheckX;
                    double dz = player.getZ() - state.lastCheckZ;
                    state.lastHorizontalDistSq = dx * dx + dz * dz;
                } else {
                    state.lastHorizontalDistSq = 0.0;
                    state.hasLastCheckPos = true;
                }
                state.lastCheckX = player.getX();
                state.lastCheckZ = player.getZ();

                tickPlayerPanic(player, state, TRIGGER_CHECK_INTERVAL);
            } else {
                // В промежуточные тики просто обновляем HUD с актуальными значениями
                PhobiaEntry highestPhobia = null;
                int highestTicks = 0;
                for (PhobiaEntry phobia : state.activePhobias) {
                    int ticks = state.panicTicksByPhobiaId.getOrDefault(phobia.id(), 0);
                    if (ticks > highestTicks) {
                        highestTicks = ticks;
                        highestPhobia = phobia;
                    }
                }
                updatePlayerHud(player, state, highestPhobia, highestTicks);
            }
        }
    }

    private void tickPlayerPanic(ServerPlayerEntity player, PlayerPhobiaState state, int tickDelta) {
        PhobiaEntry highestPhobia = null;
        int highestTicks = 0;

        for (PhobiaEntry phobia : state.activePhobias) {
            int currentTicks = state.panicTicksByPhobiaId.getOrDefault(phobia.id(), 0);
            boolean triggered = false;
            try {
                triggered = phobia.trigger().test(player);
            } catch (Exception e) {
                LOGGER.error("Ошибка при проверке триггера фобии '{}' (ID: {}) для игрока {}",
                        phobia.name(), phobia.id(), player.getName().getString(), e);
            }

            if (triggered) {
                int prevBucket = currentTicks / 40;
                currentTicks += tickDelta;
                int newBucket = currentTicks / 40;

                if (prevBucket != newBucket || currentTicks == tickDelta) {
                    playSoundTo(player, SoundEvents.ENTITY_WARDEN_HEARTBEAT,
                            0.8f,
                            1.0f + (currentTicks / (float) globalMaxPanicTicks) * 0.5f
                    );
                }
            } else if (currentTicks > 0) {
                currentTicks = Math.max(0, currentTicks - (tickDelta * 2));
            }

            state.panicTicksByPhobiaId.put(phobia.id(), currentTicks);

            if (currentTicks > highestTicks) {
                highestTicks = currentTicks;
                highestPhobia = phobia;
            }

            // Если шкала заполнилась на 100% — применяем случайное наказание!
            if (currentTicks >= globalMaxPanicTicks) {
                state.panicTicksByPhobiaId.put(phobia.id(), 0);
                executePunishment(player, phobia);
                return;
            }
        }

        updatePlayerHud(player, state, highestPhobia, highestTicks);
    }

    private void executePunishment(ServerPlayerEntity player, PhobiaEntry phobia) {
        if (!(player.getEntityWorld() instanceof ServerWorld world)) return;

        // Рулетка: любой из 7 вариантов смерти выпадает с абсолютно равным шансом (~14.3%)
        PunishmentType[] allPunishments = PunishmentType.values();
        PunishmentType chosenPunishment = allPunishments[RANDOM.nextInt(allPunishments.length)];

        player.sendMessage(Text.literal("☠ ПАНИЧЕСКАЯ АТАКА! Фобия: ")
                .formatted(Formatting.DARK_RED, Formatting.BOLD)
                .append(Text.literal(phobia.name() + " (" + phobia.shortHint() + ")").formatted(Formatting.RED))
                .append(Text.literal(" -> Исход: ").formatted(Formatting.GRAY))
                .append(Text.literal(chosenPunishment.displayName).formatted(Formatting.YELLOW, Formatting.BOLD)), false);

        switch (chosenPunishment) {
            case INSTANT_DEATH -> player.kill(world);
            case EXPLOSION -> world.createExplosion(null, player.getX(), player.getY(), player.getZ(), 3.0f, World.ExplosionSourceType.TNT);
            case MEGA_EXPLOSION -> world.createExplosion(null, player.getX(), player.getY(), player.getZ(), 5.5f, World.ExplosionSourceType.TNT);
            case LIGHTNING -> {
                LightningEntity lightning = EntityType.LIGHTNING_BOLT.create(world, SpawnReason.TRIGGERED);
                if (lightning != null) {
                    lightning.refreshPositionAfterTeleport(player.getX(), player.getY(), player.getZ());
                    world.spawnEntity(lightning);
                }
                player.damage(world, world.getDamageSources().lightningBolt(), 50.0f);
            }
            case WITHER_PANIC -> {
                player.addStatusEffect(new StatusEffectInstance(StatusEffects.WITHER, 200, 4));
                player.addStatusEffect(new StatusEffectInstance(StatusEffects.BLINDNESS, 200, 1));
            }
            case LEVITATION_TRAP -> {
                // Моментальный выстрел в стратосферу на ~100 блоков вверх с синхронизацией пакета скорости
                player.setVelocity(player.getVelocity().x, 5.2, player.getVelocity().z);
                player.networkHandler.sendPacket(new EntityVelocityUpdateS2CPacket(player));
                playSoundTo(player, SoundEvents.ENTITY_FIREWORK_ROCKET_LAUNCH, 1.0f, 0.7f);
            }
            case LAUNCH_UP -> {
                player.setVelocity(player.getVelocity().x, 3.5, player.getVelocity().z);
                player.networkHandler.sendPacket(new EntityVelocityUpdateS2CPacket(player));
            }
        }
    }

    // ==================== ПРИВАТНЫЙ HUD И ПАКЕТНЫЙ SIDEBAR НА ИГРОКА ====================

    private void updatePlayerHud(ServerPlayerEntity player, PlayerPhobiaState state, PhobiaEntry criticalPhobia, int panicTicks) {
        float percent = Math.min(1.0f, panicTicks / (float) globalMaxPanicTicks);
        String secRemaining = String.format(Locale.US, "%.1f", Math.max(0, (globalMaxPanicTicks - panicTicks) / 20.0f));
        int totalSec = globalNextPhobiaTimer / 20;
        String timerStr = String.format("%02d:%02d", totalSec / 60, totalSec % 60);

        // 1. BossBar (Сверху)
        if (globalHudPosition == HudPosition.BOSSBAR) {
            state.bossBar.setVisible(true);
            state.bossBar.setPercent(percent);
            if (criticalPhobia != null && panicTicks > 0) {
                state.bossBar.setColor(percent > 0.7f ? BossBar.Color.PURPLE : BossBar.Color.RED);
                state.bossBar.setName(Text.literal("⚠ " + criticalPhobia.name() + " (" + criticalPhobia.shortHint() + "): " + (int) (percent * 100) + "% (" + secRemaining + "с)")
                        .formatted(Formatting.RED, Formatting.BOLD));
            } else {
                state.bossBar.setColor(BossBar.Color.GREEN);
                state.bossBar.setName(Text.literal("Фобий: " + state.activePhobias.size() + " | Лимит: " + (globalMaxPanicTicks / 20) + "с | Новая через: " + timerStr)
                        .formatted(Formatting.GREEN));
            }
        } else {
            state.bossBar.setVisible(false);
        }

        // 2. ActionBar (Снизу над хотбаром)
        if (globalHudPosition == HudPosition.ACTIONBAR) {
            if (criticalPhobia != null && panicTicks > 0) {
                String bar = buildAsciiProgressBar(percent, 16);
                Text actionText = Text.literal(criticalPhobia.name() + " (" + criticalPhobia.shortHint() + ") ").formatted(Formatting.RED, Formatting.BOLD)
                        .append(Text.literal("[" + bar + "] ").formatted(Formatting.DARK_RED))
                        .append(Text.literal((int) (percent * 100) + "% (" + secRemaining + "с)").formatted(Formatting.YELLOW));
                player.sendMessage(actionText, true);
            } else if (globalNextPhobiaTimer % 20 == 0) {
                player.sendMessage(Text.literal("Фобий: " + state.activePhobias.size() + " | Лимит: " + (globalMaxPanicTicks / 20) + "с | Таймер: " + timerStr + " | /phobia")
                        .formatted(Formatting.GRAY), true);
            }
        }

        // 3. Приватный пакетный Sidebar (каждый игрок видит только свой список без записи в мир)
        if (globalHudPosition == HudPosition.SIDEBAR && !ServerPlayNetworking.canSend(player, PhobiaNet.State.ID)) {
            if (globalNextPhobiaTimer % 10 == 0) {
                sendPrivateSidebarPackets(player, state, timerStr);
            }
        } else if (state.sidebarInitialized) {
            clearPrivateSidebarPackets(player, state);
        }
    }

    private void sendPrivateSidebarPackets(ServerPlayerEntity player, PlayerPhobiaState state, String timerStr) {
        if (!state.sidebarInitialized) {
            player.networkHandler.sendPacket(new ScoreboardObjectiveUpdateS2CPacket(DUMMY_OBJECTIVE, ScoreboardObjectiveUpdateS2CPacket.ADD_MODE));
            player.networkHandler.sendPacket(new ScoreboardDisplayS2CPacket(ScoreboardDisplaySlot.SIDEBAR, DUMMY_OBJECTIVE));
            state.sidebarInitialized = true;
        }

        Map<String, Integer> newLines = new LinkedHashMap<>();
        String headerLine = "§7Новая: §e" + timerStr + " §8(" + (globalMaxPanicTicks / 20) + "с)";
        newLines.put(headerLine, 999);

        int lineScore = state.activePhobias.size();
        for (PhobiaEntry ph : state.activePhobias) {
            int ticks = state.panicTicksByPhobiaId.getOrDefault(ph.id(), 0);
            int pct = Math.min(100, (int) ((ticks / (float) globalMaxPanicTicks) * 100));
            String color = pct > 60 ? "§4§l" : (pct > 0 ? "§c" : "§a");
            String line = color + ph.name() + " §7(" + ph.shortHint() + "): §f" + pct + "%";
            newLines.put(line, lineScore--);
        }

        // Удаляем устаревшие строки с экрана клиента
        for (String oldEntry : state.sentSidebarEntries) {
            if (!newLines.containsKey(oldEntry)) {
                player.networkHandler.sendPacket(new ScoreboardScoreResetS2CPacket(oldEntry, PRIVATE_SIDEBAR_OBJ));
            }
        }

        // Отправляем актуальные строки и их значения
        for (Map.Entry<String, Integer> entry : newLines.entrySet()) {
            player.networkHandler.sendPacket(new ScoreboardScoreUpdateS2CPacket(
                    entry.getKey(),
                    PRIVATE_SIDEBAR_OBJ,
                    entry.getValue(),
                    Optional.empty(),
                    Optional.of(BlankNumberFormat.INSTANCE)
            ));
        }

        state.sentSidebarEntries.clear();
        state.sentSidebarEntries.addAll(newLines.keySet());
    }

    private void clearPrivateSidebarPackets(ServerPlayerEntity player, PlayerPhobiaState state) {
        for (String oldEntry : state.sentSidebarEntries) {
            player.networkHandler.sendPacket(new ScoreboardScoreResetS2CPacket(oldEntry, PRIVATE_SIDEBAR_OBJ));
        }
        player.networkHandler.sendPacket(new ScoreboardObjectiveUpdateS2CPacket(DUMMY_OBJECTIVE, ScoreboardObjectiveUpdateS2CPacket.REMOVE_MODE));
        state.sentSidebarEntries.clear();
        state.sidebarInitialized = false;
    }

    private String buildAsciiProgressBar(float percent, int length) {
        int filled = Math.round(percent * length);
        return "█".repeat(Math.max(0, filled)) + "░".repeat(Math.max(0, length - filled));
    }

    // ==================== СИНХРОННАЯ ВЫДАЧА РАЗНЫХ ФОБИЙ БЕЗ КОНФЛИКТОВ ====================

    private void registerIncompatiblePairs() {
        addIncompatible("Агорафобия", "Спелеофобия");
        addIncompatible("Вестифобия", "Гимнофобия");
        addIncompatible("Базифобия", "Стазифобия");
        addIncompatible("Акрофобия", "Батофобия");
        addIncompatible("Орофобия", "Батофобия");
        addIncompatible("Никтофобия", "Фотофобия");
        addIncompatible("Сибофобия", "Глюттофобия");
        addIncompatible("Гелиофобия", "Спелеофобия");
        addIncompatible("Селенофобия", "Спелеофобия");
    }

    private void addIncompatible(String a, String b) {
        INCOMPATIBLE_PHOBIAS.computeIfAbsent(a, k -> new HashSet<>()).add(b);
        INCOMPATIBLE_PHOBIAS.computeIfAbsent(b, k -> new HashSet<>()).add(a);
    }

    private boolean isCompatibleWithActive(PhobiaEntry candidate, List<PhobiaEntry> activeList) {
        Set<String> blocked = INCOMPATIBLE_PHOBIAS.get(candidate.name());
        for (PhobiaEntry active : activeList) {
            if (active.id() == candidate.id()) return false;
            if (blocked != null && blocked.contains(active.name())) return false;
        }
        return true;
    }

    private void triggerNextWaveForAll(MinecraftServer server) {
        if (globalMode == PhobiaMode.STACKING) {
            globalTargetPhobiaCount++;
        } else {
            globalTargetPhobiaCount = 1;
        }

        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            PlayerPhobiaState state = PLAYER_STATES.computeIfAbsent(player.getUuid(), uuid -> new PlayerPhobiaState(player));
            assignRandomPhobiaToPlayer(player, state, true);
        }
    }

    private void assignRandomPhobiaToPlayer(ServerPlayerEntity player, PlayerPhobiaState state, boolean announce) {
        if (ALL_PHOBIAS.isEmpty()) return;

        List<PhobiaEntry> previous = globalMode == PhobiaMode.REPLACE ? new ArrayList<>(state.activePhobias) : List.of();
        if (globalMode == PhobiaMode.REPLACE) {
            state.activePhobias.clear();
            state.panicTicksByPhobiaId.clear();
        }

        // Выбираем уникальную и совместимую фобию конкретно для этого игрока
        List<PhobiaEntry> available = new ArrayList<>();
        for (PhobiaEntry candidate : ALL_PHOBIAS) {
            if (isCompatibleWithActive(candidate, state.activePhobias)) {
                available.add(candidate);
            }
        }
        if (available.isEmpty()) {
            for (PhobiaEntry candidate : ALL_PHOBIAS) {
                if (!state.activePhobias.contains(candidate)) {
                    available.add(candidate);
                }
            }
        }
        if (available.isEmpty()) available.addAll(ALL_PHOBIAS);

        if (available.size() > previous.size()) available.removeAll(previous);
        // стараемся не выдавать то, что уже есть у другого игрока
        List<PhobiaEntry> taken = PLAYER_STATES.values().stream().filter(other -> other != state)
                .flatMap(other -> other.activePhobias.stream()).toList();
        if (!taken.containsAll(available)) available.removeAll(taken);
        PhobiaEntry chosen = available.get(RANDOM.nextInt(available.size()));
        state.activePhobias.add(chosen);
        announceToOthers(player, chosen);

        if (announce) {
            playSoundTo(player, SoundEvents.ENTITY_ELDER_GUARDIAN_CURSE, 0.7f, 1.2f);
            player.sendMessage(Text.literal("==========================================").formatted(Formatting.DARK_RED), false);
            player.sendMessage(Text.literal("⚠ ВАША НОВАЯ ФОБИЯ: ").formatted(Formatting.RED, Formatting.BOLD)
                    .append(Text.literal(chosen.name()).formatted(Formatting.YELLOW, Formatting.BOLD)), false);
            player.sendMessage(Text.literal("Суть: ").formatted(Formatting.GRAY)
                    .append(Text.literal(chosen.description()).formatted(Formatting.WHITE)), false);
            player.sendMessage(Text.literal("Время до срабатывания: ").formatted(Formatting.GRAY)
                    .append(Text.literal((globalMaxPanicTicks / 20) + " сек").formatted(Formatting.RED, Formatting.BOLD)), false);
            player.sendMessage(Text.literal("==========================================").formatted(Formatting.DARK_RED), false);
        }
    }

    private void clearAllPhobiasForAll(MinecraftServer server) {
        globalTargetPhobiaCount = 0;
        SAVED.clear();
        for (PlayerPhobiaState any : PLAYER_STATES.values()) {
            any.activePhobias.clear();
            any.panicTicksByPhobiaId.clear();
        }
        globalNextPhobiaTimer = globalIntervalTicks;
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            PlayerPhobiaState state = PLAYER_STATES.get(p.getUuid());
            if (state != null) {
                state.activePhobias.clear();
                state.panicTicksByPhobiaId.clear();
            }
            p.sendMessage(Text.literal("✔ Все фобии у всех игроков очищены, общий таймер начат заново!").formatted(Formatting.GREEN), false);
        }
    }

    private void setGlobalPanicSeconds(MinecraftServer server, ServerPlayerEntity sender, int seconds, boolean reopenMenu) {
        int clamped = Math.max(MIN_PANIC_SECONDS, Math.min(MAX_PANIC_SECONDS, seconds));
        globalMaxPanicTicks = clamped * 20;

        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            PlayerPhobiaState state = PLAYER_STATES.get(p.getUuid());
            if (state != null) {
                state.panicTicksByPhobiaId.replaceAll((id, ticks) -> Math.min(ticks, globalMaxPanicTicks - 1));
            }
            if (!reopenMenu || p != sender) {
                p.sendMessage(Text.literal("✔ Время заполнения шкалы паники установлено на: ").formatted(Formatting.GREEN)
                        .append(Text.literal(formatDuration(clamped)).formatted(Formatting.YELLOW, Formatting.BOLD)), false);
            }
        }
        if (reopenMenu && sender != null) {
            playSoundTo(sender, SoundEvents.UI_BUTTON_CLICK.value(), 0.6f, 1.2f);
            sendMainMenu(sender);
        }
    }

    private void setGlobalMode(MinecraftServer server, ServerPlayerEntity sender, PhobiaMode mode) {
        globalMode = mode;
        if (mode == PhobiaMode.REPLACE) {
            globalTargetPhobiaCount = 1;
        }
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            if (mode == PhobiaMode.REPLACE) {
                PlayerPhobiaState state = PLAYER_STATES.get(p.getUuid());
                if (state != null && state.activePhobias.size() > 1) {
                    PhobiaEntry kept = state.activePhobias.get(state.activePhobias.size() - 1);
                    state.activePhobias.clear();
                    state.panicTicksByPhobiaId.clear();
                    state.activePhobias.add(kept);
                }
            }
            if (p != sender) {
                p.sendMessage(Text.literal("✔ Общий режим изменён на: ").formatted(Formatting.GREEN)
                        .append(Text.literal(mode.displayName).formatted(Formatting.YELLOW, Formatting.BOLD)), false);
            }
        }
        if (sender != null) {
            playSoundTo(sender, SoundEvents.UI_BUTTON_CLICK.value(), 0.6f, 1.2f);
            sendMainMenu(sender);
        }
    }

    private void setGlobalHud(MinecraftServer server, ServerPlayerEntity sender, HudPosition pos) {
        globalHudPosition = pos;
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            if (p != sender) {
                p.sendMessage(Text.literal("✔ Расположение шкалы паники для всех: ").formatted(Formatting.GREEN)
                        .append(Text.literal(pos.displayName).formatted(Formatting.YELLOW, Formatting.BOLD)), false);
            }
        }
        if (sender != null) {
            playSoundTo(sender, SoundEvents.UI_BUTTON_CLICK.value(), 0.6f, 1.2f);
            sendMainMenu(sender);
        }
    }

    private String formatDuration(int totalSeconds) {
        if (totalSeconds < 60) return totalSeconds + " сек";
        int min = totalSeconds / 60;
        int sec = totalSeconds % 60;
        return sec == 0 ? min + " мин" : min + " мин " + sec + " сек";
    }

    // ==================== ИНТЕРАКТИВНОЕ МЕНЮ С ПОЛЗУНКОМ В ЧАТЕ (1.21.11 RECORDS) ====================

    private void sendMainMenu(ServerPlayerEntity player) {
        PlayerPhobiaState state = PLAYER_STATES.computeIfAbsent(player.getUuid(), uuid -> new PlayerPhobiaState(player));
        int totalSec = globalNextPhobiaTimer / 20;
        String timerStr = String.format("%02d:%02d", totalSec / 60, totalSec % 60);
        int currentPanicSec = globalMaxPanicTicks / 20;

        player.sendMessage(Text.literal("==========================================").formatted(Formatting.GOLD), false);
        player.sendMessage(Text.literal(" ☠ МЕНЮ ФОБИЙ (ОБЩИЙ ТАЙМЕР / РАЗНЫЕ СТРАХИ) ☠").formatted(Formatting.RED, Formatting.BOLD), false);

        MutableText modeRow = Text.literal(" Режим: ").formatted(Formatting.GRAY)
                .append(makeClickableButton("[Накопление]", "/phobia mode stack", globalMode == PhobiaMode.STACKING ? Formatting.GREEN : Formatting.DARK_GRAY, "Новые фобии добавляются к старым"))
                .append(Text.literal(" "))
                .append(makeClickableButton("[Замена]", "/phobia mode replace", globalMode == PhobiaMode.REPLACE ? Formatting.GREEN : Formatting.DARK_GRAY, "При новой фобии старая сбрасывается"));
        player.sendMessage(modeRow, false);

        MutableText hudRow = Text.literal(" Шкала: ").formatted(Formatting.GRAY)
                .append(makeClickableButton("[Справа]", "/phobia hud sidebar", globalHudPosition == HudPosition.SIDEBAR ? Formatting.AQUA : Formatting.DARK_GRAY, "Показывать список фобий справа экрана"))
                .append(Text.literal(" "))
                .append(makeClickableButton("[Сверху]", "/phobia hud bossbar", globalHudPosition == HudPosition.BOSSBAR ? Formatting.AQUA : Formatting.DARK_GRAY, "Показывать полосу босса сверху"))
                .append(Text.literal(" "))
                .append(makeClickableButton("[Снизу]", "/phobia hud actionbar", globalHudPosition == HudPosition.ACTIONBAR ? Formatting.AQUA : Formatting.DARK_GRAY, "Показывать шкалу над инвентарём"));
        player.sendMessage(hudRow, false);

        int minus10 = Math.max(MIN_PANIC_SECONDS, currentPanicSec - 10);
        int minus1 = Math.max(MIN_PANIC_SECONDS, currentPanicSec - 1);
        int plus1 = Math.min(MAX_PANIC_SECONDS, currentPanicSec + 1);
        int plus10 = Math.min(MAX_PANIC_SECONDS, currentPanicSec + 10);

        MutableText sliderRow = Text.literal(" Время паники: ").formatted(Formatting.GRAY)
                .append(makeClickableButton("[«-10с]", "/phobia time slider " + minus10, Formatting.RED, "Уменьшить на 10 секунд"))
                .append(Text.literal(" "))
                .append(makeClickableButton("[-1с]", "/phobia time slider " + minus1, Formatting.GOLD, "Уменьшить на 1 секунду"))
                .append(Text.literal(" [").formatted(Formatting.DARK_GRAY));

        int segments = 24;
        int activeSegment = Math.max(0, Math.min(segments - 1, (int) Math.round(((currentPanicSec - 1) / 119.0) * (segments - 1))));
        for (int i = 0; i < segments; i++) {
            int targetSec = (i == 0) ? 1 : (int) Math.round(1 + (i / (double) (segments - 1)) * 119);
            String symbol = (i == activeSegment) ? "█" : (i < activeSegment ? "═" : "─");
            Formatting segColor = (i == activeSegment) ? Formatting.YELLOW : (i < activeSegment ? Formatting.RED : Formatting.DARK_GRAY);

            MutableText segText = Text.literal(symbol).formatted(segColor, Formatting.BOLD)
                    .styled(s -> s
                            .withClickEvent(new ClickEvent.RunCommand("/phobia time slider " + targetSec))
                            .withHoverEvent(new HoverEvent.ShowText(Text.literal("Выставить: " + formatDuration(targetSec)).formatted(Formatting.YELLOW))));
            sliderRow.append(segText);
        }

        sliderRow.append(Text.literal("] ").formatted(Formatting.DARK_GRAY))
                .append(makeClickableButton("[+1с]", "/phobia time slider " + plus1, Formatting.GREEN, "Увеличить на 1 секунду"))
                .append(Text.literal(" "))
                .append(makeClickableButton("[+10с»]", "/phobia time slider " + plus10, Formatting.DARK_GREEN, "Увеличить на 10 секунд"))
                .append(Text.literal(" -> ").formatted(Formatting.GRAY))
                .append(Text.literal(formatDuration(currentPanicSec)).formatted(Formatting.YELLOW, Formatting.BOLD));
        player.sendMessage(sliderRow, false);

        player.sendMessage(Text.literal(" До новой фобии (синхронно): ").formatted(Formatting.GRAY)
                .append(Text.literal(timerStr).formatted(Formatting.YELLOW)), false);

        player.sendMessage(Text.literal(" Ваши активные фобии (" + state.activePhobias.size() + "):").formatted(Formatting.GRAY), false);
        for (PhobiaEntry ph : state.activePhobias) {
            MutableText hoverCard = Text.literal(ph.name() + "\n").formatted(Formatting.YELLOW, Formatting.BOLD)
                    .append(Text.literal(ph.description() + "\n").formatted(Formatting.WHITE))
                    .append(Text.literal("Наказание: Случайное (1 из 7 с равным шансом)").formatted(Formatting.RED));

            MutableText line = Text.literal("  • " + ph.name() + " (" + ph.shortHint() + ")").formatted(Formatting.RED)
                    .styled(s -> s.withHoverEvent(new HoverEvent.ShowText(hoverCard)));
            player.sendMessage(line, false);
        }

        MutableText actions = Text.literal(" ")
                .append(makeClickableButton("[+ Выдать всем по фобии]", "/phobia add", Formatting.YELLOW, "Выдать каждому новую случайную фобию прямо сейчас"))
                .append(Text.literal(" "))
                .append(makeClickableButton("[Очистить все]", "/phobia clear", Formatting.RED, "Сбросить все фобии у всех игроков"))
                .append(Text.literal(" "))
                .append(makeClickableButton("[Каталог 105 фобий]", "/phobia list 1", Formatting.LIGHT_PURPLE, "Открыть справочник всех фобий"));
        player.sendMessage(actions, false);
        player.sendMessage(Text.literal("==========================================").formatted(Formatting.GOLD), false);
    }

    private void sendPhobiaCatalog(ServerPlayerEntity player, int page) {
        int perPage = 10;
        int totalPages = (int) Math.ceil(ALL_PHOBIAS.size() / (double) perPage);
        int p = Math.max(1, Math.min(page, totalPages));
        int start = (p - 1) * perPage;
        int end = Math.min(start + perPage, ALL_PHOBIAS.size());

        player.sendMessage(Text.literal("==========================================").formatted(Formatting.LIGHT_PURPLE), false);
        player.sendMessage(Text.literal(" КАТАЛОГ ФОБИЙ — СТРАНИЦА " + p + " / " + totalPages).formatted(Formatting.GOLD, Formatting.BOLD), false);

        for (int i = start; i < end; i++) {
            PhobiaEntry ph = ALL_PHOBIAS.get(i);
            MutableText hover = Text.literal("Условие: ").formatted(Formatting.GRAY)
                    .append(Text.literal(ph.description() + "\n").formatted(Formatting.WHITE))
                    .append(Text.literal("Наказание: ").formatted(Formatting.GRAY))
                    .append(Text.literal("Случайное из 7 вариантов (равный шанс)").formatted(Formatting.RED));

            MutableText row = Text.literal(" " + ph.id() + ". " + ph.name()).formatted(Formatting.YELLOW)
                    .append(Text.literal(" — " + ph.shortHint()).formatted(Formatting.GRAY))
                    .styled(s -> s.withHoverEvent(new HoverEvent.ShowText(hover)));
            player.sendMessage(row, false);
        }

        MutableText nav = Text.literal(" ");
        if (p > 1) {
            nav.append(makeClickableButton("[← Назад]", "/phobia list " + (p - 1), Formatting.AQUA, "Предыдущая страница")).append(Text.literal(" "));
        }
        nav.append(makeClickableButton("[В меню]", "/phobia menu", Formatting.GOLD, "Вернуться в главное меню"));
        if (p < totalPages) {
            nav.append(Text.literal(" ")).append(makeClickableButton("[Вперёд →]", "/phobia list " + (p + 1), Formatting.AQUA, "Следующая страница"));
        }
        player.sendMessage(nav, false);
        player.sendMessage(Text.literal("==========================================").formatted(Formatting.LIGHT_PURPLE), false);
    }

    private MutableText makeClickableButton(String label, String command, Formatting color, String hoverText) {
        return Text.literal(label).formatted(color, Formatting.BOLD)
                .styled(style -> style
                        .withClickEvent(new ClickEvent.RunCommand(command))
                        .withHoverEvent(new HoverEvent.ShowText(Text.literal(hoverText).formatted(Formatting.YELLOW))));
    }

    // ==================== ВСПОМОГАТЕЛЬНЫЕ ПРОВЕРКИ (1.21.11) ====================

    private boolean isStandingOn(ServerPlayerEntity p, Block block) {
        return p.getEntityWorld().getBlockState(p.getBlockPos().down()).isOf(block);
    }

    private boolean hasBlockNearby(ServerPlayerEntity p, Block target, int radius) {
        BlockPos c = p.getBlockPos();
        for (BlockPos pos : BlockPos.iterate(c.add(-radius, -radius, -radius), c.add(radius, radius, radius))) {
            if (p.getEntityWorld().getBlockState(pos).isOf(target)) return true;
        }
        return false;
    }

    private <T extends Entity> boolean hasEntityNearby(ServerPlayerEntity p, Class<T> entityClass, double radius) {
        Box box = new Box(p.getBlockPos()).expand(radius);
        return !p.getEntityWorld().getEntitiesByClass(entityClass, box, e -> e != p && e.isAlive()).isEmpty();
    }

    private boolean hasAnyArmorEquipped(ServerPlayerEntity p) {
        return !p.getEquippedStack(EquipmentSlot.HEAD).isEmpty()
                || !p.getEquippedStack(EquipmentSlot.CHEST).isEmpty()
                || !p.getEquippedStack(EquipmentSlot.LEGS).isEmpty()
                || !p.getEquippedStack(EquipmentSlot.FEET).isEmpty();
    }

    private void add(String name, String shortHint, String desc, Predicate<ServerPlayerEntity> trig) {
        ALL_PHOBIAS.add(new PhobiaEntry(ALL_PHOBIAS.size() + 1, name, shortHint, desc, trig));
    }

    // ==================== РЕГИСТРАЦИЯ 105 НАСТОЯЩИХ ФОБИЙ ====================

    private void registerAllPhobias() {
        // --- 1-20: ПРИРОДА, СТИХИИ, ПРОСТРАНСТВО И ПОГОДА ---
        add("Акрофобия", "Высота >85", "Боязнь высоты! Не поднимайтесь выше Y = 85!", p -> p.getY() > 85);
        add("Батофобия", "Глубина <45", "Боязнь глубины! Не спускайтесь ниже Y = 45!", p -> p.getY() < 45);
        add("Никтофобия", "Темнота", "Боязнь темноты! Уровень света не должен быть ниже 5!", p -> p.getEntityWorld().getLightLevel(p.getBlockPos().up()) < 5);
        add("Фотофобия", "Яркий свет", "Боязнь яркого света! Не выходите на свет ярче 13!", p -> p.getEntityWorld().getLightLevel(p.getBlockPos().up()) > 13);
        add("Гелиофобия", "Солнце днём", "Боязнь солнца! Не стойте под открытым небом днём!", p -> p.getEntityWorld().isDay() && p.getEntityWorld().isSkyVisible(p.getBlockPos()));
        add("Селенофобия", "Луна ночью", "Боязнь луны! Не выходите под открытое небо ночью!", p -> p.getEntityWorld().isNight() && p.getEntityWorld().isSkyVisible(p.getBlockPos()));
        add("Омброфобия", "Дождь", "Боязнь дождя! Не попадайте под осадки!", ServerPlayerEntity::isTouchingWaterOrRain);
        add("Астрафобия", "Гроза", "Боязнь грома и молний! Спрячьтесь глубже Y = 50 в грозу!", p -> p.getEntityWorld().isThundering() && p.getY() > 50);
        add("Гидрофобия", "Касание воды", "Боязнь воды! Не касайтесь воды!", Entity::isTouchingWater);
        add("Талассофобия", "Вода рядом", "Боязнь водоёмов! Рядом не должно быть воды (4 блока)!", p -> hasBlockNearby(p, Blocks.WATER, 4));
        add("Хионофобия", "Снег", "Боязнь снега! Не наступайте на снег и сугробы!", p -> isStandingOn(p, Blocks.SNOW_BLOCK) || p.getEntityWorld().getBlockState(p.getBlockPos()).isOf(Blocks.SNOW));
        add("Криофобия", "Лёд рядом", "Боязнь холода и льда! Рядом не должно быть льда!", p -> hasBlockNearby(p, Blocks.ICE, 3) || hasBlockNearby(p, Blocks.PACKED_ICE, 3));
        add("Пирофобия", "Огонь/Лава", "Боязнь огня! Не приближайтесь к пламени и лаве!", p -> p.isOnFire() || hasBlockNearby(p, Blocks.LAVA, 3) || hasBlockNearby(p, Blocks.FIRE, 3));
        add("Агорафобия", "Открытое небо", "Боязнь открытых пространств! Над головой должна быть крыша!", p -> p.getEntityWorld().isSkyVisible(p.getBlockPos()));
        add("Клаустрофобия", "Низкий потолок", "Боязнь замкнутых пространств! Над головой (2 блока вверх) должен быть воздух!", p -> !p.getEntityWorld().getBlockState(p.getBlockPos().up(2)).isAir());
        add("Спелеофобия", "Пещеры", "Боязнь пещер и подземелий! Выберитесь туда, где видно небо!", p -> !p.getEntityWorld().isSkyVisible(p.getBlockPos()));
        add("Хилофобия", "Лесной биом", "Боязнь леса! Покиньте лесной биом!", p -> p.getEntityWorld().getBiome(p.getBlockPos()).matchesKey(BiomeKeys.FOREST) || p.getEntityWorld().getBiome(p.getBlockPos()).matchesKey(BiomeKeys.BIRCH_FOREST));
        add("Эремофобия", "Пустыня", "Боязнь пустынь! Покиньте пустынный биом!", p -> p.getEntityWorld().getBiome(p.getBlockPos()).matchesKey(BiomeKeys.DESERT));
        add("Орофобия", "Горы >110", "Боязнь гор! Не поднимайтесь выше Y = 110!", p -> p.getY() > 110);
        add("Какофобия", "Земля/Грязь", "Боязнь грязи! Не стойте на земле и подзоле!", p -> isStandingOn(p, Blocks.DIRT) || isStandingOn(p, Blocks.PODZOL));

        // --- 21-55: ЖИВОТНЫЕ, НАСЕКОМЫЕ И СУЩЕСТВА ---
        add("Арахнофобия", "Пауки", "Боязнь пауков! Не подходите к паукам ближе 8 блоков!", p -> hasEntityNearby(p, SpiderEntity.class, 8));
        add("Энтомофобия", "Чешуйницы", "Боязнь насекомых! Рядом не должно быть чешуйниц и эндермитов!", p -> hasEntityNearby(p, SilverfishEntity.class, 8) || hasEntityNearby(p, EndermiteEntity.class, 8));
        add("Апифобия", "Пчёлы", "Боязнь пчёл! Не подходите к пчёлам ближе 8 блоков!", p -> hasEntityNearby(p, BeeEntity.class, 8));
        add("Айлурофобия", "Кошки", "Боязнь кошек! Не подходите к котам и оцелотам ближе 7 блоков!", p -> hasEntityNearby(p, CatEntity.class, 7) || hasEntityNearby(p, OcelotEntity.class, 7));
        add("Кинофобия", "Волки", "Боязнь собак и волков! Не подходите к волкам ближе 7 блоков!", p -> hasEntityNearby(p, WolfEntity.class, 7));
        add("Эквинфобия", "Лошади", "Боязнь лошадей! Не подходите к лошадям, ослам и мулам!", p -> hasEntityNearby(p, HorseEntity.class, 7) || hasEntityNearby(p, DonkeyEntity.class, 7));
        add("Бовинофобия", "Коровы", "Боязнь крупного скота! Не подходите к коровам!", p -> hasEntityNearby(p, CowEntity.class, 6));
        add("Суидофобия", "Свиньи/Пиглины", "Боязнь свиней! Не подходите к свиньям и пиглинам!", p -> hasEntityNearby(p, PigEntity.class, 6) || hasEntityNearby(p, PiglinEntity.class, 8));
        add("Овифобия", "Овцы", "Боязнь овец! Не подходите к овцам ближе 6 блоков!", p -> hasEntityNearby(p, SheepEntity.class, 6));
        add("Орнитофобия", "Птицы", "Боязнь птиц! Не подходите к курицам и попугаям!", p -> hasEntityNearby(p, ChickenEntity.class, 6) || hasEntityNearby(p, ParrotEntity.class, 6));
        add("Алекторофобия", "Курицы", "Боязнь кур! Держитесь от куриц за 7 блоков!", p -> hasEntityNearby(p, ChickenEntity.class, 7));
        add("Хироптерофобия", "Летучие мыши", "Боязнь летучих мышей! Держитесь от них за 7 блоков!", p -> hasEntityNearby(p, BatEntity.class, 7));
        add("Батрахофобия", "Аксолотли/Лягушки", "Боязнь земноводных! Не подходите к лягушкам и аксолотлям!", p -> hasEntityNearby(p, FrogEntity.class, 6) || hasEntityNearby(p, AxolotlEntity.class, 6));
        add("Ранидафобия", "Лягушки", "Боязнь лягушек! Рядом не должно быть лягушек!", p -> hasEntityNearby(p, FrogEntity.class, 7));
        add("Хелонофобия", "Черепахи", "Боязнь черепах! Не подходите к черепахам ближе 6 блоков!", p -> hasEntityNearby(p, TurtleEntity.class, 6));
        add("Ихтиофобия", "Рыбы", "Боязнь рыб! Не подплывайте к рыбам!", p -> hasEntityNearby(p, FishEntity.class, 6));
        add("Галеофобия", "Стражи/Утопленники", "Боязнь морских хищников! Не подплывайте к стражам и утопленникам!", p -> hasEntityNearby(p, GuardianEntity.class, 10) || hasEntityNearby(p, DrownedEntity.class, 9));
        add("Лепорифобия", "Кролики", "Боязнь кроликов! Не подходите к кроликам ближе 6 блоков!", p -> hasEntityNearby(p, RabbitEntity.class, 6));
        add("Вульпефобия", "Лисы", "Боязнь лисиц! Не подходите к лисам ближе 6 блоков!", p -> hasEntityNearby(p, FoxEntity.class, 6));
        add("Урсофобия", "Медведи/Панды", "Боязнь медведей! Не подходите к белым медведям и пандам!", p -> hasEntityNearby(p, PolarBearEntity.class, 8) || hasEntityNearby(p, PandaEntity.class, 8));
        add("Камелофобия", "Ламы/Верблюды", "Боязнь верблюдов и лам! Не подходите к ним ближе 7 блоков!", p -> hasEntityNearby(p, LlamaEntity.class, 7) || hasEntityNearby(p, CamelEntity.class, 7));
        add("Некрофобия", "Зомби/Скелеты", "Боязнь мертвецов! Не подходите к зомби и скелетам!", p -> hasEntityNearby(p, ZombieEntity.class, 8) || hasEntityNearby(p, SkeletonEntity.class, 8));
        add("Остеофобия", "Скелеты", "Боязнь костей и скелетов! Держитесь от скелетов за 9 блоков!", p -> hasEntityNearby(p, SkeletonEntity.class, 9));
        add("Фазмофобия", "Фантомы/Гасты", "Боязнь призраков! Не подпускайте фантомов и гастов!", p -> hasEntityNearby(p, PhantomEntity.class, 15) || hasEntityNearby(p, GhastEntity.class, 20));
        add("Виккафобия", "Ведьмы", "Боязнь ведьм! Не приближайтесь к ведьмам на 10 блоков!", p -> hasEntityNearby(p, WitchEntity.class, 10));
        add("Тератофобия", "Криперы/Варден", "Боязнь чудовищ! Держитесь подальше от криперов и варденов!", p -> hasEntityNearby(p, CreeperEntity.class, 10) || hasEntityNearby(p, WardenEntity.class, 18));
        add("Антропофобия", "Жители", "Боязнь людей! Не подходите к деревенским жителям ближе 7 блоков!", p -> hasEntityNearby(p, VillagerEntity.class, 7));
        add("Демофобия", "Толпа мобов", "Боязнь толпы! Рядом не должно быть больше 2 существ!", p -> p.getEntityWorld().getEntitiesByClass(LivingEntity.class, new Box(p.getBlockPos()).expand(6), e -> e != p && e.isAlive()).size() > 2);
        add("Монофобия", "Одиночество", "Боязнь одиночества! Рядом должен быть хоть 1 моб в радиусе 12 блоков!", p -> p.getEntityWorld().getEntitiesByClass(LivingEntity.class, new Box(p.getBlockPos()).expand(12), e -> e != p && e.isAlive()).isEmpty());
        add("Автоматонофобия", "Големы", "Боязнь статуй! Не подходите к железным и снежным големам!", p -> hasEntityNearby(p, IronGolemEntity.class, 9) || hasEntityNearby(p, SnowGolemEntity.class, 9));
        add("Моллюскофобия", "Спруты", "Боязнь моллюсков! Не подплывайте к спрутам!", p -> hasEntityNearby(p, SquidEntity.class, 8));
        add("Миксофобия", "Слизни", "Боязнь слизи! Не подходите к слизням и магма-кубам!", p -> hasEntityNearby(p, SlimeEntity.class, 8));
        add("Ксенофобия", "Эндермены", "Боязнь чужаков! Не подходите к Эндерменам!", p -> hasEntityNearby(p, EndermanEntity.class, 12));
        add("Погонофобия", "Торговцы", "Боязнь бородатых людей! Не подходите к странствующим торговцам!", p -> hasEntityNearby(p, WanderingTraderEntity.class, 8));
        add("Зоофобия", "Животные", "Общая боязнь животных! Рядом не должно быть мирных животных!", p -> hasEntityNearby(p, AnimalEntity.class, 5));

        // --- 56-85: ПРЕДМЕТЫ, МАТЕРИАЛЫ И ОКРУЖЕНИЕ ---
        add("Дендрофобия", "Брёвна", "Боязнь деревьев! Не подходите к брёвнам ближе 3 блоков!", p -> {
            BlockPos c = p.getBlockPos();
            for (BlockPos pos : BlockPos.iterate(c.add(-3, -2, -3), c.add(3, 2, 3))) {
                if (p.getEntityWorld().getBlockState(pos).isIn(BlockTags.LOGS)) return true;
            }
            return false;
        });
        add("Филлофобия", "Листва", "Боязнь листьев! Не стойте рядом с листвой деревьев!", p -> {
            BlockPos c = p.getBlockPos();
            for (BlockPos pos : BlockPos.iterate(c.add(-2, -1, -2), c.add(2, 2, 2))) {
                if (p.getEntityWorld().getBlockState(pos).isIn(BlockTags.LEAVES)) return true;
            }
            return false;
        });
        add("Антофобия", "Цветы", "Боязнь цветов! Не подходите к цветам ближе 3 блоков!", p -> {
            BlockPos c = p.getBlockPos();
            for (BlockPos pos : BlockPos.iterate(c.add(-3, -1, -3), c.add(3, 1, 3))) {
                if (p.getEntityWorld().getBlockState(pos).isIn(BlockTags.FLOWERS)) return true;
            }
            return false;
        });
        add("Ботанофобия", "Дёрн (Трава)", "Боязнь растений! Не стойте на дёрне (блоке травы)!", p -> isStandingOn(p, Blocks.GRASS_BLOCK));
        add("Микофобия", "Грибы", "Боязнь грибов! Рядом не должно быть грибов!", p -> hasBlockNearby(p, Blocks.RED_MUSHROOM, 3) || hasBlockNearby(p, Blocks.BROWN_MUSHROOM, 3));
        add("Псаммофобия", "Песок", "Боязнь песка! Не наступайте на песок!", p -> isStandingOn(p, Blocks.SAND) || isStandingOn(p, Blocks.RED_SAND));
        add("Литофобия", "Камень/Булыга", "Боязнь камня! Не подходите к булыжнику и обычному камню!", p -> hasBlockNearby(p, Blocks.COBBLESTONE, 2) || isStandingOn(p, Blocks.STONE));
        add("Металлофобия", "Железо", "Боязнь металлов! Не подходите к железным блокам и рудам!", p -> hasBlockNearby(p, Blocks.IRON_ORE, 3) || hasBlockNearby(p, Blocks.IRON_BLOCK, 3));
        add("Аурофобия", "Золото", "Боязнь золота! Не держите золото и не подходите к золотой руде!", p -> hasBlockNearby(p, Blocks.GOLD_ORE, 3) || p.getMainHandStack().isOf(Items.GOLD_INGOT));
        add("Плутофобия", "Алмазы/Изумруды", "Боязнь богатства! Уберите алмазы и изумруды!", p -> {
            Item item = p.getMainHandStack().getItem();
            return item == Items.DIAMOND || item == Items.EMERALD || hasBlockNearby(p, Blocks.DIAMOND_ORE, 3);
        });
        add("Гиалофобия", "Стекло", "Боязнь стекла! Рядом не должно быть стеклянных блоков!", p -> hasBlockNearby(p, Blocks.GLASS, 3));
        add("Библиофобия", "Книги/Полки", "Боязнь книг! Не подходите к книжным полкам и не держите книги!", p -> hasBlockNearby(p, Blocks.BOOKSHELF, 3) || p.getMainHandStack().isOf(Items.BOOK));
        add("Сомнофобия", "Кровати", "Боязнь сна! Не подходите к кроватям ближе 4 блоков!", p -> {
            BlockPos c = p.getBlockPos();
            for (BlockPos pos : BlockPos.iterate(c.add(-4, -2, -4), c.add(4, 2, 4))) {
                if (p.getEntityWorld().getBlockState(pos).isIn(BlockTags.BEDS)) return true;
            }
            return false;
        });
        add("Айхмофобия", "Мечи/Топоры", "Боязнь острых предметов! Не держите в руке меч или топор!", p -> p.getMainHandStack().isIn(ItemTags.SWORDS) || p.getMainHandStack().isIn(ItemTags.AXES));
        add("Белонефобия", "Кактусы/Стрелы", "Боязнь игл и стрел! Не подходите к кактусам и не держите стрелы!", p -> hasBlockNearby(p, Blocks.CACTUS, 4) || p.getMainHandStack().isOf(Items.ARROW));
        add("Токсофобия", "Луки/Арбалеты", "Боязнь стрельбы! Уберите лук и арбалет из рук!", p -> p.getMainHandStack().getItem() instanceof BowItem || p.getMainHandStack().getItem() instanceof CrossbowItem);
        add("Эргазиофобия", "Кирки/Лопаты", "Боязнь работы! Уберите кирку и лопату из рук!", p -> p.getMainHandStack().isIn(ItemTags.PICKAXES) || p.getMainHandStack().isIn(ItemTags.SHOVELS));
        add("Кенофобия", "Пустая рука", "Боязнь пустоты! В главной руке должен быть предмет!", p -> p.getMainHandStack().isEmpty());
        add("Вестифобия", "Надетая броня", "Боязнь одежды! Снимите с себя всю броню!", this::hasAnyArmorEquipped);
        add("Гимнофобия", "Без брони", "Боязнь наготы! На вас должен быть надет хотя бы 1 элемент брони!", p -> !hasAnyArmorEquipped(p));
        add("Хроматофобия", "Цветная шерсть", "Боязнь ярких цветов! Не подходите к цветной шерсти!", p -> {
            BlockPos c = p.getBlockPos();
            for (BlockPos pos : BlockPos.iterate(c.add(-2, -1, -2), c.add(2, 1, 2))) {
                if (p.getEntityWorld().getBlockState(pos).isIn(BlockTags.WOOL)) return true;
            }
            return false;
        });
        add("Меланофобия", "Обсидиан/Уголь", "Боязнь чёрного цвета! Не подходите к обсидиану и углю!", p -> hasBlockNearby(p, Blocks.OBSIDIAN, 3) || hasBlockNearby(p, Blocks.COAL_BLOCK, 3));
        add("Лейкофобия", "Диорит/Кварц", "Боязнь белого цвета! Не подходите к диориту и кварцу!", p -> hasBlockNearby(p, Blocks.DIORITE, 3) || hasBlockNearby(p, Blocks.QUARTZ_BLOCK, 3));
        add("Эритрофобия", "Редстоун", "Боязнь красного цвета! Не подходите к редстоуну!", p -> hasBlockNearby(p, Blocks.REDSTONE_ORE, 3) || hasBlockNearby(p, Blocks.REDSTONE_BLOCK, 3));
        add("Ксантофобия", "Снопы сена", "Боязнь жёлтого цвета! Не подходите к снопам сена!", p -> hasBlockNearby(p, Blocks.HAY_BLOCK, 3));
        add("Пиротехнофобия", "TNT/Порох", "Боязнь взрывчатки! Не подходите к TNT и не держите порох!", p -> hasBlockNearby(p, Blocks.TNT, 5) || p.getMainHandStack().isOf(Items.GUNPOWDER));
        add("Климакофобия", "Лестницы", "Боязнь лестниц! Не подходите к лестницам!", p -> hasBlockNearby(p, Blocks.LADDER, 2));
        add("Трипофобия", "Ульи/Губки", "Боязнь скопления отверстий! Не подходите к губкам и ульям!", p -> hasBlockNearby(p, Blocks.SPONGE, 3) || hasBlockNearby(p, Blocks.BEE_NEST, 4));
        add("Копрофобия", "Гнилая плоть", "Боязнь гнили! Не держите в руках гнилую плоть!", p -> p.getMainHandStack().isOf(Items.ROTTEN_FLESH));
        add("Карнофобия", "Мясо в руке", "Боязнь мяса! Не держите в руках сырое или жареное мясо!", p -> {
            Item i = p.getMainHandStack().getItem();
            return i == Items.BEEF || i == Items.COOKED_BEEF || i == Items.PORKCHOP || i == Items.COOKED_PORKCHOP || i == Items.CHICKEN || i == Items.COOKED_CHICKEN;
        });

        // --- 86-105: ДЕЙСТВИЯ, СОСТОЯНИЯ ОРГАНИЗМА И ЧУВСТВА ---
        add("Сибофобия", "Голод (<7)", "Боязнь голода! Сытость не должна падать ниже 7 ножек!", p -> p.getHungerManager().getFoodLevel() < 14);
        add("Фагофобия", "Еда в руке", "Боязнь глотания! Не держите никакую еду в главной руке!", p -> p.getMainHandStack().contains(DataComponentTypes.FOOD));
        add("Глюттофобия", "Полная сытость", "Боязнь переедания! Не ходите с полной сытостью (20 ед.)!", p -> p.getHungerManager().getFoodLevel() >= 20);
        add("Гемофобия", "Мало ХП (<7)", "Боязнь крови и ран! Здоровье не должно падать ниже 7 сердец!", p -> p.getHealth() < 14.0f);
        add("Танатофобия", "Тотем/Кости", "Боязнь смерти! Не держите тотем бессмертия или кости!", p -> p.getMainHandStack().isOf(Items.TOTEM_OF_UNDYING) || p.getMainHandStack().isOf(Items.BONE));
        add("Тахофобия", "Бег (Спринт)", "Боязнь высокой скорости! Не бегайте на спринте!", Entity::isSprinting);
        add("Базифобия", "Ходьба", "Боязнь ходьбы! Замрите и не ходите!", p -> {
            PlayerPhobiaState st = PLAYER_STATES.get(p.getUuid());
            // За 5 тиков нормальная ходьба даёт смещение > ~0.5 блока (0.25 в квадрате)
            return st != null && st.lastHorizontalDistSq > 0.06;
        });
        add("Стазифобия", "Стояние", "Боязнь стоять на месте! Постоянно двигайтесь!", p -> {
            PlayerPhobiaState st = PLAYER_STATES.get(p.getUuid());
            return st != null && st.lastHorizontalDistSq < 0.01;
        });
        add("Аэрофобия", "Прыжки/Полёт", "Боязнь полёта и отрыва от земли! Не прыгайте и не падайте!", p -> !p.isOnGround() && !p.isTouchingWater());
        add("Катофобия", "Приседание", "Боязнь наклоняться вниз! Не зажимайте Shift (приседание)!", Entity::isSneaking);
        add("Аблютофобия", "Плавание", "Боязнь купания! Не плавайте в воде!", Entity::isSwimming);
        add("Анемофобия", "Двери рядом", "Боязнь сквозняков! Не подходите к дверям!", p -> {
            BlockPos c = p.getBlockPos();
            for (BlockPos pos : BlockPos.iterate(c.add(-2, -1, -2), c.add(2, 2, 2))) {
                if (p.getEntityWorld().getBlockState(pos).isIn(BlockTags.DOORS)) return true;
            }
            return false;
        });
        add("Пнигофобия", "Ныряние", "Боязнь удушья! Не ныряйте под воду с головой!", Entity::isSubmergedInWater);
        add("Термофобия", "Жара/Незер", "Боязнь жары! Не находитесь в пустыне или Незере!", p -> p.getEntityWorld().getRegistryKey() == World.NETHER || p.getEntityWorld().getBiome(p.getBlockPos()).matchesKey(BiomeKeys.DESERT));
        add("Психрофобия", "Мороз/Тайга", "Боязнь мороза! Не находитесь в снежных биомах!", p -> p.getEntityWorld().getBiome(p.getBlockPos()).matchesKey(BiomeKeys.SNOWY_PLAINS) || p.getEntityWorld().getBiome(p.getBlockPos()).matchesKey(BiomeKeys.TAIGA));
        add("Амаксофобия", "Транспорт", "Боязнь транспорта! Не садитесь в лодки, вагонетки и на лошадей!", Entity::hasVehicle);
        add("Механофобия", "Печки/Поршни", "Боязнь механизмов! Не подходите к печкам и поршням!", p -> hasBlockNearby(p, Blocks.FURNACE, 3) || hasBlockNearby(p, Blocks.PISTON, 3));
        add("Клептофобия", "Сундуки/Бочки", "Боязнь кражи! Не подходите к сундукам и бочкам!", p -> hasBlockNearby(p, Blocks.CHEST, 4) || hasBlockNearby(p, Blocks.BARREL, 4));
        add("Тектонофобия", "Доски/Кирпичи", "Боязнь построек! Не стойте на досках и кирпичах!", p -> {
            BlockPos below = p.getBlockPos().down();
            return p.getEntityWorld().getBlockState(below).isIn(BlockTags.PLANKS) || p.getEntityWorld().getBlockState(below).isOf(Blocks.BRICKS);
        });
        add("Космофобия", "Измерение Энд", "Боязнь пустоты космоса! Не находитесь в Энде!", p -> p.getEntityWorld().getRegistryKey() == World.END);
    }
}