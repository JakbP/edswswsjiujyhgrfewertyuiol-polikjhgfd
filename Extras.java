package soulcards;

import io.papermc.paper.event.player.PlayerTradeEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.entity.AreaEffectCloudApplyEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionType;

import java.util.*;

// /string, endless villager trades, carrying villagers and two recipes
public class Extras implements Listener, CommandExecutor {

    private final SoulCards plugin;
    private final NamespacedKey villagerKey;
    private final Map<UUID, Long> stringReady = new HashMap<>();

    Extras(SoulCards plugin) {
        this.plugin = plugin;
        villagerKey = new NamespacedKey(plugin, "villager");

        ShapedRecipe apple = new ShapedRecipe(new NamespacedKey(plugin, "cheap_golden_apple"),
                new ItemStack(Material.GOLDEN_APPLE));
        apple.shape(" N ", "NAN", " N ");
        apple.setIngredient('N', Material.GOLD_NUGGET);
        apple.setIngredient('A', Material.APPLE);
        plugin.getServer().addRecipe(apple);

        ShapedRecipe web = new ShapedRecipe(new NamespacedKey(plugin, "cobweb"),
                new ItemStack(Material.COBWEB));
        web.shape("S S", " S ", "S S");
        web.setIngredient('S', Material.STRING);
        plugin.getServer().addRecipe(web);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) return true;
        long now = System.currentTimeMillis();
        long left = stringReady.getOrDefault(p.getUniqueId(), 0L) - now;
        if (left > 0) {
            p.sendMessage(Component.text("/string is ready in " + (left / 1000 + 1) + "s", NamedTextColor.RED));
            return true;
        }
        PlayerInventory inventory = p.getInventory();
        int filled = 0;
        // Storage slots only (hotbar and main inventory), and only empty ones
        for (int slot = 0; slot < 36; slot++) {
            ItemStack item = inventory.getItem(slot);
            if (item == null || item.getType().isAir()) {
                inventory.setItem(slot, new ItemStack(Material.STRING, 64));
                filled++;
            }
        }
        if (filled > 0) stringReady.put(p.getUniqueId(), now + 30000);
        p.sendMessage(Component.text(filled > 0 ? "Filled " + filled + " slots with string."
                : "Your inventory is full.", NamedTextColor.GREEN));
        return true;
    }

    // ---------- Strength II and Speed II only come from cards ----------

    @EventHandler(ignoreCancelled = true)
    public void onEffect(EntityPotionEffectEvent e) {
        PotionEffect effect = e.getNewEffect();
        if (!(e.getEntity() instanceof Player p) || effect == null || effect.getAmplifier() < 1) return;
        if (!effect.getType().equals(PotionEffectType.STRENGTH)
                && !effect.getType().equals(PotionEffectType.SPEED)) return;
        // Card abilities count as PLUGIN, and admins may still use /effect
        if (e.getCause() == EntityPotionEffectEvent.Cause.PLUGIN
                || e.getCause() == EntityPotionEffectEvent.Cause.COMMAND) return;
        e.setCancelled(true);
        // Give level I instead, so potions and beacons are not wasted
        plugin.getServer().getScheduler().runTask(plugin, () -> p.addPotionEffect(
                new PotionEffect(effect.getType(), effect.getDuration(), 0, effect.isAmbient())));
    }

    // ---------- no instant damage ----------

    private boolean harming(PotionType type) {
        return type == PotionType.HARMING || type == PotionType.STRONG_HARMING;
    }

    private boolean harming(PotionMeta meta) {
        return harming(meta.getBasePotionType()) || meta.hasCustomEffect(PotionEffectType.INSTANT_DAMAGE);
    }

    // Splash potions, lingering potions and tipped arrows, from players, mobs or dispensers
    @EventHandler(ignoreCancelled = true)
    public void onLaunch(ProjectileLaunchEvent e) {
        boolean potion = e.getEntity() instanceof ThrownPotion thrown && harming(thrown.getPotionMeta());
        boolean arrow = e.getEntity() instanceof Arrow shot && (harming(shot.getBasePotionType())
                || shot.hasCustomEffect(PotionEffectType.INSTANT_DAMAGE));
        if (potion || arrow) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrink(PlayerItemConsumeEvent e) {
        if (e.getItem().getItemMeta() instanceof PotionMeta meta && harming(meta)) e.setCancelled(true);
    }

    // Lingering clouds that already existed
    @EventHandler(ignoreCancelled = true)
    public void onCloud(AreaEffectCloudApplyEvent e) {
        AreaEffectCloud cloud = e.getEntity();
        if (harming(cloud.getBasePotionType()) || cloud.hasCustomEffect(PotionEffectType.INSTANT_DAMAGE)) {
            e.setCancelled(true);
        }
    }

    // ---------- endless trades ----------

    private void restock(AbstractVillager villager) {
        List<MerchantRecipe> recipes = new ArrayList<>(villager.getRecipes());
        recipes.forEach(r -> r.setUses(0));
        villager.setRecipes(recipes);
    }

    @EventHandler
    public void onTrade(PlayerTradeEvent e) { e.setIncreaseTradeUses(false); }

    // ---------- carrying villagers ----------

    private boolean isCarried(ItemStack item) {
        return item != null && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(villagerKey);
    }

    @EventHandler(ignoreCancelled = true)
    public void onInteractEntity(PlayerInteractEntityEvent e) {
        Player p = e.getPlayer();
        // Stops the carried egg spawning a baby when used on a villager
        if (isCarried(p.getInventory().getItem(e.getHand()))) {
            e.setCancelled(true);
            return;
        }
        if (!(e.getRightClicked() instanceof AbstractVillager trader)) return;
        if (!(trader instanceof Villager villager) || !p.isSneaking()) {
            restock(trader);
            return;
        }
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND || !villager.isValid()) return;
        if (p.getInventory().firstEmpty() == -1) {
            p.sendMessage(Component.text("Make space in your inventory first.", NamedTextColor.RED));
            return;
        }
        if (villager.isTrading()) {
            p.sendMessage(Component.text("Someone is trading with that villager.", NamedTextColor.RED));
            return;
        }
        EntitySnapshot snapshot = villager.createSnapshot();
        if (snapshot == null) return;

        ItemStack egg = new ItemStack(Material.VILLAGER_SPAWN_EGG);
        ItemMeta meta = egg.getItemMeta();
        meta.displayName(Component.text("Carried Villager", NamedTextColor.GREEN));
        meta.lore(List.of(Component.text("Profession: " + villager.getProfession().getKey().getKey()),
                Component.text("Level: " + villager.getVillagerLevel())));
        meta.setMaxStackSize(1);
        meta.getPersistentDataContainer().set(villagerKey, PersistentDataType.STRING, snapshot.getAsString());
        egg.setItemMeta(meta);
        villager.remove();
        p.getInventory().addItem(egg);
    }

    @EventHandler
    public void onPlace(PlayerInteractEvent e) {
        if (!isCarried(e.getItem())) return;
        e.setCancelled(true);
        Block clicked = e.getClickedBlock();
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || clicked == null) return;
        Block space = clicked.getRelative(e.getBlockFace());
        if (!space.isPassable() || !space.getRelative(0, 1, 0).isPassable()) return;
        String saved = e.getItem().getItemMeta().getPersistentDataContainer()
                .get(villagerKey, PersistentDataType.STRING);
        Entity placed = Bukkit.getEntityFactory().createEntitySnapshot(saved)
                .createEntity(space.getLocation().add(0.5, 0, 0.5));
        if (placed.isValid()) e.getItem().setAmount(e.getItem().getAmount() - 1);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDispense(BlockDispenseEvent e) {
        if (isCarried(e.getItem())) e.setCancelled(true);
    }
}
