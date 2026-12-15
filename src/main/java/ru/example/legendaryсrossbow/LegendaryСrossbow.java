package ru.example.legendarycrossbow;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.*;
import org.bukkit.persistence.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import java.util.*;

public class LegendaryCrossbow extends JavaPlugin implements Listener {
    private NamespacedKey legendaryKey, ammoKey, modeKey;
    private static final double[] SPREAD = {-12.0, -6.0, 6.0, 12.0};
    private final Map<UUID, Long> charging = new HashMap<>();

    @Override
    public void onEnable() {
        legendaryKey = new NamespacedKey(this, "five_shot_crossbow");
        ammoKey = new NamespacedKey(this, "crossbow_ammo");
        modeKey = new NamespacedKey(this, "crossbow_mode");
        getServer().getPluginManager().registerEvents(this, this);
        new BukkitRunnable() {
            @Override
            public void run() {
                charging.entrySet().removeIf(e -> {
                    Player p = Bukkit.getPlayer(e.getKey());
                    if (p == null || !p.isOnline() || !p.isHandRaised() || !isLegendary(p.getInventory().getItem(p.getHandRaised()))) return true;
                    long ms = System.currentTimeMillis() - e.getValue();
                    double prog = Math.min(1.0, ms / 7000.0);
                    int filled = (int) (prog * 20);
                    String bar = "█".repeat(filled) + "░".repeat(20 - filled);
                    if (prog >= 1.0) {
                        p.sendActionBar(Component.text("✦ МАГАЗИН ЗАРЯЖЕН (5/5) ✦", NamedTextColor.GREEN, TextDecoration.BOLD));
                        return true;
                    }
                    p.sendActionBar(Component.text(String.format("Зарядка: [%s] %.1f сек.", bar, (7000.0 - ms) / 1000.0), NamedTextColor.GOLD));
                    return false;
                });
            }
        }.runTaskTimer(this, 0L, 2L);
    }

    @Override
    public boolean onCommand(@NotNull CommandSender s, @NotNull Command c, @NotNull String l, @NotNull String[] a) {
        if (!(s instanceof Player p)) return true;
        ItemStack bow = new ItemStack(Material.CROSSBOW);
        ItemMeta m = bow.getItemMeta();
        m.displayName(Component.text("✦ Арбач ✦", NamedTextColor.GOLD, TextDecoration.BOLD).decoration(TextDecoration.ITALIC, false));
        m.lore(List.of(
                Component.text("ЛЕГЕНДАРНОЕ ОРУЖИЕ", NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD).decoration(TextDecoration.ITALIC, false),
                Component.text("Магазин на 5 зарядов (перезарядка 7 сек.)", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false),
                Component.text("• Очередь: 5 выстрелов по 1 стреле", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false),
                Component.text("• Shift + ЛКМ: сменить режим (Очередь / Залп)", NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false)
        ));
        m.addEnchant(Enchantment.QUICK_CHARGE, -23, true);
        m.addEnchant(Enchantment.PIERCING, 4, true);
        m.setUnbreakable(true);
        m.addItemFlags(ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_UNBREAKABLE);
        PersistentDataContainer pdc = m.getPersistentDataContainer();
        pdc.set(legendaryKey, PersistentDataType.BYTE, (byte) 1);
        pdc.set(ammoKey, PersistentDataType.INTEGER, 0);
        pdc.set(modeKey, PersistentDataType.STRING, "SINGLE");
        bow.setItemMeta(m);
        p.getInventory().addItem(bow);
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
        return true;
    }

    private boolean isLegendary(ItemStack i) {
        return i != null && i.getType() == Material.CROSSBOW && i.hasItemMeta()
                && Objects.equals(i.getItemMeta().getPersistentDataContainer().get(legendaryKey, PersistentDataType.BYTE), (byte) 1);
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        ItemStack item = e.getItem();
        if (!isLegendary(item)) return;
        Player p = e.getPlayer();
        Action act = e.getAction();
        if (p.isSneaking() && (act == Action.LEFT_CLICK_AIR || act == Action.LEFT_CLICK_BLOCK)) {
            ItemMeta m = item.getItemMeta();
            PersistentDataContainer pdc = m.getPersistentDataContainer();
            String next = pdc.getOrDefault(modeKey, PersistentDataType.STRING, "SINGLE").equals("SINGLE") ? "BURST" : "SINGLE";
            pdc.set(modeKey, PersistentDataType.STRING, next);
            item.setItemMeta(m);
            p.sendActionBar(Component.text("Режим: " + (next.equals("SINGLE") ? "ОДИНОЧНЫЙ (по 1)" : "ЗАЛП (все сразу)"), NamedTextColor.AQUA));
            p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 1f, 1.5f);
            return;
        }
        if ((act == Action.RIGHT_CLICK_AIR || act == Action.RIGHT_CLICK_BLOCK) && item.getItemMeta() instanceof CrossbowMeta cm && !cm.hasChargedProjectiles()) {
            charging.put(p.getUniqueId(), System.currentTimeMillis());
        }
    }

    @EventHandler
    public void onShoot(EntityShootBowEvent e) {
        if (!(e.getEntity() instanceof Player p) || !isLegendary(e.getBow()) || !(e.getBow().getItemMeta() instanceof CrossbowMeta meta)) return;
        charging.remove(p.getUniqueId());
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        int ammo = pdc.getOrDefault(ammoKey, PersistentDataType.INTEGER, 0);
        if (ammo <= 0) ammo = 5;
        String mode = pdc.getOrDefault(modeKey, PersistentDataType.STRING, "SINGLE");
        Entity proj = e.getProjectile();
        Location loc = proj.getLocation();

        if (mode.equals("BURST")) {
            for (int i = 0; i < ammo - 1 && i < SPREAD.length; i++) {
                double rad = Math.toRadians(SPREAD[i]);
                Vector v = proj.getVelocity().clone();
                v.setX(v.getX() * Math.cos(rad) - v.getZ() * Math.sin(rad)).setZ(v.getX() * Math.sin(rad) + v.getZ() * Math.cos(rad));
                spawnExtra(p, proj, loc, v);
            }
            pdc.set(ammoKey, PersistentDataType.INTEGER, 0);
            e.getBow().setItemMeta(meta);
            p.sendActionBar(Component.text("Заряды: 0/5 (Перезарядка)", NamedTextColor.RED));
            p.getWorld().playSound(p.getLocation(), Sound.ENTITY_WITHER_SHOOT, 0.7f, 1.4f);
        } else {
            ammo--;
            pdc.set(ammoKey, PersistentDataType.INTEGER, ammo);
            if (ammo > 0) {
                ItemStack nextProj = proj instanceof SpectralArrow ? new ItemStack(Material.SPECTRAL_ARROW)
                        : proj instanceof Firework fw ? createFw(fw) : new ItemStack(Material.ARROW);
                meta.setChargedProjectiles(List.of(nextProj));
                ItemStack updated = e.getBow().clone();
                updated.setItemMeta(meta);
                int slot = p.getInventory().getHeldItemSlot();
                Bukkit.getScheduler().runTask(this, () -> { if (isLegendary(p.getInventory().getItem(slot))) p.getInventory().setItem(slot, updated); });
                p.sendActionBar(Component.text("Осталось зарядов: " + ammo + "/5", NamedTextColor.GOLD, TextDecoration.BOLD));
            } else {
                e.getBow().setItemMeta(meta);
                p.sendActionBar(Component.text("Заряды: 0/5 (Перезарядка)", NamedTextColor.RED));
            }
            p.getWorld().playSound(p.getLocation(), Sound.ENTITY_ARROW_SHOOT, 1f, 1.3f);
        }
        p.getWorld().spawnParticle(Particle.FLAME, loc, 8, 0.1, 0.1, 0.1, 0.02);
    }

    private ItemStack createFw(Firework fw) {
        ItemStack i = new ItemStack(Material.FIREWORK_ROCKET);
        i.setItemMeta(fw.getFireworkMeta());
        return i;
    }

    private void spawnExtra(Player p, Entity orig, Location loc, Vector v) {
        if (orig instanceof AbstractArrow src) {
            AbstractArrow dst;
            if (orig instanceof SpectralArrow) {
                dst = loc.getWorld().spawn(loc, SpectralArrow.class);
            } else {
                Arrow aDst = loc.getWorld().spawn(loc, Arrow.class);
                if (src instanceof Arrow aSrc) aDst.setBasePotionType(aSrc.getBasePotionType());
                dst = aDst;
            }
            dst.setShooter(p); dst.setVelocity(v); dst.setDamage(src.getDamage()); dst.setCritical(src.isCritical());
            dst.setPierceLevel(src.getPierceLevel()); dst.setFireTicks(src.getFireTicks()); dst.setPickupStatus(AbstractArrow.PickupStatus.CREATIVE_ONLY);
        } else if (orig instanceof Firework src) {
            Firework dst = loc.getWorld().spawn(loc, Firework.class);
            dst.setFireworkMeta(src.getFireworkMeta()); dst.setShotAtAngle(true); dst.setShooter(p); dst.setVelocity(v);
        }
    }
}
