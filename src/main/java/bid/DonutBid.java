package bid;

import com.google.gson.Gson;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal;

public class DonutBid implements ClientModInitializer {

    static class Config {
        String day = "";
        double earned, spent;
        int picture, theme, corner;
    }

    static final Item[] PICTURES = {Items.DIAMOND, Items.EMERALD, Items.NETHER_STAR, Items.ELYTRA,
            Items.SPAWNER, Items.TOTEM_OF_UNDYING, Items.DRAGON_HEAD, Items.CHEST, Items.CAKE};
    static final int[] COLORS = {0xFF55FF55, 0xFFFF55FF, 0xFF55FFFF, 0xFFFFAA00, 0xFFFF5555};
    static final String[] COLOR_NAMES = {"Green", "Pink", "Aqua", "Gold", "Red"};
    static final String[] CORNERS = {"Top left", "Top right", "Bottom left", "Bottom right"};

    static Config cfg = new Config();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("donutbid.json");

    // Anchored at both ends, so a player typing "x paid you $1B" in chat is ignored
    private static final Pattern GOT = Pattern.compile("^(\\.?\\w{1,16}) paid you \\$\\s?([\\d,.]+)([KMB]?)\\.?$");
    private static final Pattern SENT = Pattern.compile("^You paid (\\.?\\w{1,16}) \\$\\s?([\\d,.]+)([KMB]?)\\.?$");

    private final Map<String, Double> bids = new HashMap<>();
    private long endsAt = 0; // 0 means no auction
    private boolean openMenu;

    @Override
    public void onInitializeClient() {
        load();

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> dispatcher.register(
            literal("bid")
                .executes(c -> { openMenu = true; return 1; })
                .then(literal("start").executes(c -> start(60))
                    .then(argument("seconds", IntegerArgumentType.integer(10, 3600))
                        .executes(c -> start(IntegerArgumentType.getInteger(c, "seconds")))))
                .then(literal("stop").executes(c -> { finish(); return 1; }))
                .then(literal("reset").executes(c -> { reset(); say("Today's profit reset."); return 1; }))
                .then(literal("test").executes(c -> { celebrate("Test", 1_000_000); return 1; }))));

        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay) read(message.getString().replaceAll("§.", "").trim());
        });

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (openMenu) { openMenu = false; mc.gui.setScreen(new MenuScreen()); }
            if (endsAt != 0 && System.currentTimeMillis() >= endsAt) finish();
        });

        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("donutbid", "hud"),
                (ctx, tick) -> draw(ctx));
    }

    private int start(int seconds) {
        bids.clear();
        endsAt = System.currentTimeMillis() + seconds * 1000L;
        say("Auction started for " + seconds + "s. Highest total /pay wins.");
        return 1;
    }

    private void finish() {
        if (endsAt == 0) return;
        endsAt = 0;
        if (bids.isEmpty()) { say("Auction over. No bids."); return; }
        var top = top();
        say("WINNER: " + top.getKey() + " with " + money(top.getValue()));
        bids.forEach((name, total) -> {
            if (!name.equals(top.getKey())) say("Lost: " + name + " paid " + money(total));
        });
        celebrate(top.getKey(), top.getValue());
    }

    private Map.Entry<String, Double> top() {
        return Collections.max(bids.entrySet(), Map.Entry.comparingByValue());
    }

    private void read(String line) {
        Matcher got = GOT.matcher(line), sent = SENT.matcher(line);
        if (got.matches()) {
            double amount = amount(got);
            newDay();
            cfg.earned += amount;
            save();
            if (endsAt != 0) bids.merge(got.group(1), amount, Double::sum);
            else celebrate(got.group(1), amount);
        } else if (sent.matches()) {
            newDay();
            cfg.spent += amount(sent);
            save();
        }
    }

    private static double amount(Matcher m) {
        try {
            double v = Double.parseDouble(m.group(2).replace(",", ""));
            return switch (m.group(3)) { case "K" -> v * 1e3; case "M" -> v * 1e6; case "B" -> v * 1e9; default -> v; };
        } catch (NumberFormatException e) { return 0; }
    }

    static String money(double v) {
        String sign = v < 0 ? "-$" : "$";
        double a = Math.abs(v);
        if (a >= 1e9) return sign + String.format(Locale.ROOT, "%.2fB", a / 1e9);
        if (a >= 1e6) return sign + String.format(Locale.ROOT, "%.2fM", a / 1e6);
        if (a >= 1e3) return sign + String.format(Locale.ROOT, "%.1fK", a / 1e3);
        return sign + String.format(Locale.ROOT, "%.0f", a);
    }

    private void celebrate(String from, double amount) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        mc.gui.hud.setTimes(5, 50, 15);
        mc.gui.hud.setSubtitle(Component.literal("§efrom " + from));
        mc.gui.hud.setTitle(Component.literal("§a§l+" + money(amount)));
        mc.player.playSound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
        mc.particleEngine.createTrackingEmitter(mc.player, ParticleTypes.TOTEM_OF_UNDYING, 30);
        Random r = new Random();
        for (int i = 0; i < 150; i++)
            mc.level.addParticle(ParticleTypes.FIREWORK, mc.player.getX(), mc.player.getY() + 2, mc.player.getZ(),
                    r.nextGaussian() * 0.15, r.nextGaussian() * 0.15, r.nextGaussian() * 0.15);
    }

    private void draw(GuiGraphicsExtractor ctx) {
        Minecraft mc = Minecraft.getInstance();
        newDay();
        int w = 150, h = endsAt == 0 ? 20 : 46;
        int x = cfg.corner % 2 == 0 ? 6 : ctx.guiWidth() - w - 6;
        int y = cfg.corner < 2 ? 6 : ctx.guiHeight() - h - 30;
        int color = COLORS[cfg.theme];
        ctx.fill(x, y, x + w, y + h, 0xB0000000);
        ctx.fill(x, y, x + w, y + 2, color);
        ctx.text(mc.font, "Today: " + money(cfg.earned - cfg.spent), x + 6, y + 8, color);
        if (endsAt == 0) return;
        long left = Math.max(0, (endsAt - System.currentTimeMillis() + 999) / 1000);
        ctx.item(new ItemStack(PICTURES[cfg.picture]), x + 6, y + 23);
        String bid = bids.isEmpty() ? "No bids yet" : top().getKey() + " " + money(top().getValue());
        ctx.text(mc.font, bid, x + 28, y + 22, 0xFFFFFFFF);
        ctx.text(mc.font, left + "s left", x + 28, y + 34, 0xFFAAAAAA);
    }

    static void reset() { cfg.earned = 0; cfg.spent = 0; save(); }

    private static void newDay() {
        String today = LocalDate.now().toString();
        if (!today.equals(cfg.day)) { cfg.day = today; reset(); }
    }

    private static void say(String s) {
        var player = Minecraft.getInstance().player;
        if (player != null) player.sendSystemMessage(Component.literal("§6[Bid] §f" + s));
    }

    static void save() {
        try { Files.writeString(FILE, new Gson().toJson(cfg)); }
        catch (Exception e) { System.err.println("DonutBid save failed: " + e); }
    }

    private static void load() {
        try {
            if (Files.exists(FILE)) cfg = new Gson().fromJson(Files.readString(FILE), Config.class);
        } catch (Exception e) { System.err.println("DonutBid load failed: " + e); }
        if (cfg == null) cfg = new Config();
    }
}
