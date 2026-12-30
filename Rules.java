package soulcards;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import com.destroystokyo.paper.event.player.PlayerLaunchProjectileEvent;
import org.bukkit.Material;
import org.bukkit.Statistic;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.PlayerItemBreakEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.io.File;
import java.io.IOException;
import java.util.*;

// Item limits, mace cooldown and combat logging
public class Rules implements Listener {

    private static final Map<Material, Integer> LIMITS = Map.of(
            Material.NETHERITE_HELMET, 1, Material.NETHERITE_CHESTPLATE, 1,
            Material.NETHERITE_LEGGINGS, 1, Material.NETHERITE_BOOTS, 1,
            Material.NETHERITE_SWORD, 1, Material.NETHERITE_AXE, 1,
            Material.MACE, 3);

    private final SoulCards plugin;
    private final File file;
    private final YamlConfiguration made;
    private final Map<UUID, Long> maceReady = new HashMap<>();
    private final Map<UUID, Long> combat = new HashMap<>();
    private final Map<UUID, UUID> attackers = new HashMap<>();
    private final Map<UUID, Integer> carts = new HashMap<>();
    private final Set<UUID> totemUsed = new HashSet<>();

    Rules(SoulCards plugin) {
        this.plugin = plugin;
        file = new File(plugin.getDataFolder(), "limits.yml");
        made = YamlConfiguration.loadConfiguration(file);
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
    }

    private void save() {
        try {
            made.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save limits.yml: " + e.getMessage());
        }
    }

    boolean resetLimit(String name) {
        Material type = Material.matchMaterial(name);
        if (type == null || !LIMITS.containsKey(type)) return false;
        made.set(type.name(), 0);
        save();
        return true;
    }

    // ---------- limits ----------

    private boolean full(Material type) {
        return LIMITS.containsKey(type) && made.getInt(type.name()) >= LIMITS.get(type);
    }

    private void take(InventoryClickEvent e) {
        if (e.getCurrentItem() == null) return;
        Material type = e.getCurrentItem().getType();
        if (!LIMITS.containsKey(type)) return;
        // Only a plain click with an empty cursor, so one click always means one item
        boolean plain = (e.getClick() == ClickType.LEFT || e.getClick() == ClickType.RIGHT)
                && e.getCursor().getType().isAir();
        if (full(type) || !plain) {
            e.setCancelled(true);
            e.getWhoClicked().sendMessage(Component.text(full(type)
                    ? "The server limit for this item has been reached."
                    : "Click it normally with an empty cursor.", NamedTextColor.RED));
            return;
        }
        made.set(type.name(), made.getInt(type.name()) + 1);
        save();
        plugin.getServer().broadcast(Component.text(e.getWhoClicked().getName() + " made a "
                + type.name() + " (" + made.getInt(type.name()) + "/" + LIMITS.get(type) + ")",
                NamedTextColor.GOLD));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCraft(CraftItemEvent e) {
        take(e);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSmith(SmithItemEvent e) {
        if (e.getCurrentItem() != null && eventOnly(e.getCurrentItem().getType())) {
            e.setCancelled(true);
        }
    }

    // Netherite armour, sword and axe only come from server events
    private boolean eventOnly(Material type) {
        return type != Material.MACE && LIMITS.containsKey(type);
    }

    // Hides the result in the smithing table
    @EventHandler
    public void onPrepareSmith(PrepareSmithingEvent e) {
        if (e.getResult() != null && eventOnly(e.getResult().getType())) e.setResult(null);
    }

    @EventHandler(ignoreCancelled = true)
    public void onCrafter(CrafterCraftEvent e) {
        if (LIMITS.containsKey(e.getResult().getType())) e.setCancelled(true);
    }

    // Dropped limited items survive lava, fire and explosions
    @EventHandler(ignoreCancelled = true)
    public void onItemDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Item item && LIMITS.containsKey(item.getItemStack().getType())) {
            e.setCancelled(true);
            item.setFireTicks(0);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onItemBurn(EntityCombustEvent e) {
        if (e.getEntity() instanceof Item item && LIMITS.containsKey(item.getItemStack().getType())) {
            e.setCancelled(true);
        }
    }

    // A destroyed item frees up its place in the limit
    private void release(Material type) {
        if (!LIMITS.containsKey(type) || made.getInt(type.name()) <= 0) return;
        made.set(type.name(), made.getInt(type.name()) - 1);
        save();
        plugin.getServer().broadcast(Component.text("A " + type.name() + " was destroyed and can be made again.",
                NamedTextColor.GOLD));
    }

    @EventHandler
    public void onWornOut(PlayerItemBreakEvent e) { release(e.getBrokenItem().getType()); }

    // Also covers items lost to the void or despawning
    @EventHandler
    public void onItemGone(EntityRemoveEvent e) {
        if (!(e.getEntity() instanceof Item item)) return;
        if (e.getCause() == EntityRemoveEvent.Cause.DESPAWN
                || e.getCause() == EntityRemoveEvent.Cause.OUT_OF_WORLD) {
            release(item.getItemStack().getType());
        }
    }

    // ---------- end crystals, TNT minecarts and totems ----------

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onCrystalDamage(EntityDamageByEntityEvent e) {
        // Still lets players break the crystals themselves
        if (e.getDamager() instanceof EnderCrystal && !(e.getEntity() instanceof EnderCrystal)) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onCrystalBlocks(EntityExplodeEvent e) {
        if (e.getEntity() instanceof EnderCrystal) e.blockList().clear();
    }

    // TNT minecarts hit players harder: cart-damage in config.yml multiplies what gets through armour
    @SuppressWarnings("deprecation")
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCartDamage(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player)
                || !(e.getDamageSource().getDirectEntity() instanceof org.bukkit.entity.minecart.ExplosiveMinecart)) return;
        double wanted = landed(e) * plugin.getConfig().getDouble("cart-damage", 1.6);
        while (landed(e) < wanted && e.getDamage() < 200) e.setDamage(e.getDamage() + 0.5);
    }

    // Health plus absorption the hit will take off
    @SuppressWarnings("deprecation")
    private double landed(EntityDamageEvent e) {
        return e.getFinalDamage() - e.getDamage(EntityDamageEvent.DamageModifier.ABSORPTION);
    }

    // Respawn anchors (and beds, which share this damage type) hurt nothing
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onAnchorDamage(EntityDamageEvent e) {
        if (e.getDamageSource().getDamageType() == DamageType.BAD_RESPAWN_POINT) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onAnchorBlocks(BlockExplodeEvent e) {
        if (e.getExplodedBlockState() != null
                && e.getExplodedBlockState().getType() == Material.RESPAWN_ANCHOR) {
            e.blockList().clear();
        }
    }

    private boolean fighting(Player p) {
        return combat.getOrDefault(p.getUniqueId(), 0L) > System.currentTimeMillis();
    }

    @EventHandler(ignoreCancelled = true)
    public void onCart(EntityPlaceEvent e) {
        Player p = e.getPlayer();
        if (p == null || e.getEntity().getType() != EntityType.TNT_MINECART || !fighting(p)) return;
        int used = carts.getOrDefault(p.getUniqueId(), 0);
        if (used >= 3) {
            e.setCancelled(true);
            p.sendMessage(Component.text("Only 3 TNT minecarts per fight.", NamedTextColor.RED));
            return;
        }
        carts.put(p.getUniqueId(), used + 1);
    }

    @EventHandler(ignoreCancelled = true)
    public void onTotem(EntityResurrectEvent e) {
        if (!(e.getEntity() instanceof Player p) || !fighting(p)) return;
        if (!totemUsed.add(p.getUniqueId())) e.setCancelled(true);
    }

    // ---------- ender pearls (always off) and elytra in combat ----------

    @EventHandler(ignoreCancelled = true)
    public void onThrow(PlayerLaunchProjectileEvent e) {
        if (e.getProjectile() instanceof EnderPearl) {
            e.setCancelled(true);
            e.getPlayer().sendMessage(Component.text("Ender pearls are disabled.", NamedTextColor.RED));
        }
    }

    // Stops pearls already in the air or held in stasis chambers
    @EventHandler(ignoreCancelled = true)
    public void onPearlLand(PlayerTeleportEvent e) {
        if (e.getCause() == PlayerTeleportEvent.TeleportCause.ENDER_PEARL) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onGlide(EntityToggleGlideEvent e) {
        if (e.isGliding() && e.getEntity() instanceof Player p && fighting(p)) e.setCancelled(true);
    }

    // ---------- new player protection ----------

    @EventHandler
    public void onFirstJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (!p.hasPlayedBefore()) {
            made.set("protected." + p.getUniqueId(), true);
            save();
        }
        if (isProtected(p)) {
            p.sendMessage(Component.text("You are protected from PvP for your first 30 minutes of play. "
                    + "Attacking ends it.", NamedTextColor.GREEN));
        }
    }

    // 36000 ticks is 30 minutes of time spent on the server
    boolean isProtected(Player p) {
        return made.getBoolean("protected." + p.getUniqueId())
                && p.getStatistic(Statistic.PLAY_ONE_MINUTE) < 36000;
    }

    private void endProtection(Player p) {
        if (!isProtected(p)) return;
        made.set("protected." + p.getUniqueId(), null);
        save();
        p.sendMessage(Component.text("Your PvP protection has ended.", NamedTextColor.RED));
    }

    void endProtectionIfNearPlayers(Player p) {
        boolean near = p.getWorld().getPlayers().stream()
                .anyMatch(o -> o != p && o.getLocation().distanceSquared(p.getLocation()) <= 900);
        if (near) endProtection(p);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onProtectedHit(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victim)) return;
        Object source = e.getDamager();
        if (source instanceof Projectile shot) source = shot.getShooter();
        if (!(source instanceof Player attacker) || attacker.equals(victim)) return;
        if (isProtected(victim)) {
            e.setCancelled(true);
            attacker.sendActionBar(Component.text("That player is new and protected.", NamedTextColor.RED));
        } else {
            endProtection(attacker);
        }
    }

    // ---------- mace cooldown ----------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMace(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player p) || !(e.getEntity() instanceof LivingEntity)) return;
        if (e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        if (p.getInventory().getItemInMainHand().getType() != Material.MACE) return;
        if (plugin.isCardHit(e.getEntity())) return; // card moves are not mace swings
        long now = System.currentTimeMillis();
        long left = maceReady.getOrDefault(p.getUniqueId(), 0L) - now;
        if (left > 0) {
            e.setCancelled(true);
            p.sendActionBar(Component.text("Mace ready in " + (left / 1000 + 1) + "s", NamedTextColor.RED));
            return;
        }
        maceReady.put(p.getUniqueId(), now + 15000);
        p.setCooldown(Material.MACE, 300);
    }

    // ---------- combat timer ----------

    private void tag(Player p, Player other) {
        combat.put(p.getUniqueId(), System.currentTimeMillis() + 30000);
        attackers.put(p.getUniqueId(), other.getUniqueId());
        p.setGliding(false);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victim)) return;
        Object source = e.getDamager();
        if (source instanceof Projectile shot) source = shot.getShooter();
        if (!(source instanceof Player attacker) || attacker.equals(victim)) return;
        tag(victim, attacker);
        // The attacker is tagged too, but keeps their own last attacker
        combat.put(attacker.getUniqueId(), System.currentTimeMillis() + 30000);
        attackers.putIfAbsent(attacker.getUniqueId(), victim.getUniqueId());
        attacker.setGliding(false);
    }

    private void tick() {
        long now = System.currentTimeMillis();
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            Long until = combat.get(p.getUniqueId());
            if (until == null) continue;
            if (until <= now) {
                clear(p.getUniqueId());
                p.sendActionBar(Component.text("You are out of combat.", NamedTextColor.GREEN));
            } else if (!plugin.isDeck(p.getInventory().getItemInMainHand())) {
                p.sendActionBar(Component.text("In combat: " + ((until - now) / 1000 + 1) + "s",
                        NamedTextColor.RED));
            }
        }
    }

    long combatSeconds(Player p) {
        long left = combat.getOrDefault(p.getUniqueId(), 0L) - System.currentTimeMillis();
        return left > 0 ? left / 1000 + 1 : 0;
    }

    private void clear(UUID id) {
        combat.remove(id);
        attackers.remove(id);
        carts.remove(id);
        totemUsed.remove(id);
    }

    // Who to credit when a player dies by logging out
    Player lastAttacker(Player p) {
        UUID id = attackers.get(p.getUniqueId());
        return id == null ? null : plugin.getServer().getPlayer(id);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        var reason = e.getReason();
        boolean left = reason == PlayerQuitEvent.QuitReason.DISCONNECTED
                || reason == PlayerQuitEvent.QuitReason.TIMED_OUT;
        if (left && combat.getOrDefault(p.getUniqueId(), 0L) > System.currentTimeMillis()) {
            p.setHealth(0);
            plugin.getServer().broadcast(Component.text(p.getName() + " logged out in combat.",
                    NamedTextColor.RED));
        }
        clear(p.getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent e) { clear(e.getPlayer().getUniqueId()); }
}
