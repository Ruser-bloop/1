package ru.example.legendarycrossbow;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.entity.SpectralArrow;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.CrossbowMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class LegendaryCrossbow extends JavaPlugin implements Listener {

    private NamespacedKey legendaryKey;
    private NamespacedKey ammoKey;
    private NamespacedKey modeKey;

    private static final int MAX_AMMO = 5;
    private static final double[] SPREAD_ANGLES = {-12.0, -6.0, 6.0, 12.0};
    private final Map<UUID, Long> chargingPlayers = new HashMap<>();

    @Override
    public void onEnable() {
        this.legendaryKey = new NamespacedKey(this, "five_shot_crossbow");
        this.ammoKey = new NamespacedKey(this, "crossbow_ammo");
        this.modeKey = new NamespacedKey(this, "crossbow_mode");
        getServer().getPluginManager().registerEvents(this, this);
        startChargeBarTask();
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("Команда доступна только игрокам.", NamedTextColor.RED));
            return true;
        }

        player.getInventory().addItem(createLegendaryCrossbow());
        player.sendMessage(Component.text("Вы получили легендарное оружие: ", NamedTextColor.GOLD)
                .append(Component.text("Многозарядный Арбач", NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD)));
        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
        return true;
    }

    private ItemStack createLegendaryCrossbow() {
        ItemStack crossbow = new ItemStack(Material.CROSSBOW);
        ItemMeta meta = crossbow.getItemMeta();

        if (meta != null) {
            meta.displayName(Component.text("✦ Многозарядный Арбач ✦", NamedTextColor.GOLD, TextDecoration.BOLD)
                    .decoration(TextDecoration.ITALIC, false));

            meta.lore(List.of(
                    Component.text("ЛЕГЕНДАРНОЕ ОРУЖИЕ", NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD)
                            .decoration(TextDecoration.ITALIC, false),
                    Component.empty(),
                    Component.text("Магазин на 5 зарядов за одну", NamedTextColor.GRAY)
                            .decoration(TextDecoration.ITALIC, false),
                    Component.text("перезарядку (7 секунд).", NamedTextColor.GRAY)
                            .decoration(TextDecoration.ITALIC, false),
                    Component.empty(),
                    Component.text("• Очередь: 5 одиночных выстрелов", NamedTextColor.YELLOW)
                            .decoration(TextDecoration.ITALIC, false),
                    Component.text("• Shift + ЛКМ: сменить режим", NamedTextColor.AQUA)
                            .decoration(TextDecoration.ITALIC, false),
                    Component.text("• Неразрушимый корпус", NamedTextColor.AQUA)
                            .decoration(TextDecoration.ITALIC, false)
            ));

            meta.addEnchant(Enchantment.QUICK_CHARGE, -23, true);
            meta.addEnchant(Enchantment.PIERCING, 4, true);
            meta.setUnbreakable(true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_UNBREAKABLE);

            PersistentDataContainer pdc = meta.getPersistentDataContainer();
            pdc.set(legendaryKey, PersistentDataType.BYTE, (byte) 1);
            pdc.set(ammoKey, PersistentDataType.INTEGER, 0);
            pdc.set(modeKey, PersistentDataType.STRING, "SINGLE"); // SINGLE или BURST

            crossbow.setItemMeta(meta);
        }

        return crossbow;
    }

    private boolean isLegendaryCrossbow(ItemStack item) {
        if (item == null || item.getType() != Material.CROSSBOW || !item.hasItemMeta()) return false;
        Byte val = item.getItemMeta().getPersistentDataContainer().get(legendaryKey, PersistentDataType.BYTE);
        return val != null && val == 1;
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        ItemStack item = event.getItem();
        if (!isLegendaryCrossbow(item)) return;

        Player player = event.getPlayer();
        Action action = event.getAction();

        // Переключение режима по Shift + ЛКМ
        if (player.isSneaking() && (action == Action.LEFT_CLICK_AIR || action == Action.LEFT_CLICK_BLOCK)) {
            ItemMeta meta = item.getItemMeta();
            PersistentDataContainer pdc = meta.getPersistentDataContainer();
            String currentMode = pdc.getOrDefault(modeKey, PersistentDataType.STRING, "SINGLE");
            String nextMode = currentMode.equals("SINGLE") ? "BURST" : "SINGLE";

            pdc.set(modeKey, PersistentDataType.STRING, nextMode);
            item.setItemMeta(meta);

            String modeName = nextMode.equals("SINGLE") ? "ОДИНОЧНЫЙ (по 1 стреле)" : "ЗАЛП (все заряды сразу)";
            player.sendActionBar(Component.text("Режим стрельбы: ", NamedTextColor.GOLD)
                    .append(Component.text(modeName, NamedTextColor.AQUA, TextDecoration.BOLD)));
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.5f);
            return;
        }

        // Начало 7-секундной зарядки, если арбалет пустой
        if ((action == Action.RIGHT_CLICK_AIR || action == Action.RIGHT_CLICK_BLOCK)
                && item.getItemMeta() instanceof CrossbowMeta crossbowMeta
                && !crossbowMeta.hasChargedProjectiles()) {
            chargingPlayers.put(player.getUniqueId(), System.currentTimeMillis());
        }
    }

    private void startChargeBarTask() {
        new BukkitRunnable() {
            @Override
            public void run() {
                if (chargingPlayers.isEmpty()) return;

                chargingPlayers.entrySet().removeIf(entry -> {
                    Player player = Bukkit.getPlayer(entry.getKey());
                    if (player == null || !player.isOnline() || !player.isHandRaised()) {
                        return true;
                    }

                    ItemStack activeItem = player.getInventory().getItem(player.getHandRaised());
                    if (!isLegendaryCrossbow(activeItem)) {
                        return true;
                    }

                    long elapsedMs = System.currentTimeMillis() - entry.getValue();
                    double progress = Math.min(1.0, elapsedMs / 7000.0);

                    int totalBars = 20;
                    int filledBars = (int) (progress * totalBars);
                    String bar = "█".repeat(filledBars) + "░".repeat(totalBars - filledBars);

                    if (progress >= 1.0) {
                        player.sendActionBar(Component.text("✦ МАГАЗИН ЗАРЯЖЕН (5/5) ✦", NamedTextColor.GREEN, TextDecoration.BOLD));
                        return true;
                    } else {
                        double remainingSec = Math.max(0.0, (7000.0 - elapsedMs) / 1000.0);
                        String text = String.format("Зарядка: [%s] %.1f сек.", bar, remainingSec);
                        player.sendActionBar(Component.text(text, NamedTextColor.GOLD));
                        return false;
                    }
                });
            }
        }.runTaskTimer(this, 0L, 2L);
    }

    @EventHandler
    public void onCrossbowShoot(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;

        ItemStack bow = event.getBow();
        if (!isLegendaryCrossbow(bow) || !(bow.getItemMeta() instanceof CrossbowMeta meta)) return;

        chargingPlayers.remove(player.getUniqueId());

        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        int currentAmmo = pdc.getOrDefault(ammoKey, PersistentDataType.INTEGER, 0);
        String mode = pdc.getOrDefault(modeKey, PersistentDataType.STRING, "SINGLE");

        // Если магазин был пуст — значит игрок только что завершил 7-секундную зарядку
        if (currentAmmo <= 0) {
            currentAmmo = MAX_AMMO;
        }

        Entity mainProjectile = event.getProjectile();
        Location spawnLoc = mainProjectile.getLocation();

        if (mode.equals("BURST")) {
            // Режим ЗАЛПА: выпускаем все оставшиеся заряды веером
            int extraShots = currentAmmo - 1;
            Vector baseVelocity = mainProjectile.getVelocity();

            for (int i = 0; i < extraShots && i < SPREAD_ANGLES.length; i++) {
                Vector rotatedVelocity = rotateAroundY(baseVelocity.clone(), Math.toRadians(SPREAD_ANGLES[i]));
