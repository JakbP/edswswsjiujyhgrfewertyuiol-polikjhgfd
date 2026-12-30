package soulcards;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.TileState;
import org.bukkit.block.data.BlockData;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.command.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.AbstractVillager;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Hanging;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.io.File;
import java.io.IOException;
import java.util.*;

public class SoulCards extends JavaPlugin implements Listener {

    private static final int MAX_LEVEL = 4;

    enum Card { DASH, GRAPPLE, WALL, FROST, PULSE, VANISH, STRENGTH, INFERNO, GRAVITY, MIRROR, THIEF, TIME, STORM, SPEED, BLOOD, TIDE, NATURE, ECHO, TITAN, HUNTER }

    private final Map<UUID, List<Card>> hands = new HashMap<>();
    private final Map<UUID, Integer> selected = new HashMap<>();
    private final Map<String, Long> cooldowns = new HashMap<>();
    private final Map<String, Long> steals = new HashMap<>();
    private final Set<Block> walls = new HashSet<>();
    private final Map<Block, BlockData> nether = new HashMap<>();
    private NamespacedKey rerollKey;
    private NamespacedKey restoreKey;
    private NamespacedKey upgradeKey;
    private NamespacedKey swapKey;
    private NamespacedKey repairKey;
    private NamespacedKey expanderKey;
    private Rules rules;
    private final Map<UUID, Long> hudPause = new HashMap<>();
    private Altars altars;
    private final Map<UUID, Long> lastCrouch = new HashMap<>();
    private final Map<UUID, Long> nextAbility = new HashMap<>();
    private final Map<UUID, Long> silenced = new HashMap<>();
    private final Map<UUID, Deque<Location>> history = new HashMap<>();
    private final Map<UUID, Long> mirrors = new HashMap<>();
    private final Map<UUID, Card> borrowed = new HashMap<>();
    private final Random random = new Random();
    private NamespacedKey deckKey;
    private File dataFile;
    private YamlConfiguration data;
    private File levelFile;
    private YamlConfiguration levels;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        deckKey = new NamespacedKey(this, "deck");
        rerollKey = new NamespacedKey(this, "reroller");
        ShapelessRecipe recipe = new ShapelessRecipe(rerollKey, reroller());
        recipe.addIngredient(Material.ENCHANTED_GOLDEN_APPLE);
        recipe.addIngredient(Material.OMINOUS_TRIAL_KEY);
        recipe.addIngredient(Material.NETHER_STAR);
        getServer().addRecipe(recipe);

        restoreKey = new NamespacedKey(this, "restorer");
        ShapelessRecipe restore = new ShapelessRecipe(restoreKey, restorer());
        restore.addIngredient(Material.PLAYER_HEAD);
        restore.addIngredient(Material.NETHER_STAR);
        restore.addIngredient(Material.ANCIENT_DEBRIS);
        getServer().addRecipe(restore);

        upgradeKey = new NamespacedKey(this, "upgrader");
        ShapedRecipe upgrade = new ShapedRecipe(upgradeKey, upgrader());
        upgrade.shape("PPP", "PHP", "PBP");
        upgrade.setIngredient('P', Material.PAPER);
        upgrade.setIngredient('H', Material.PLAYER_HEAD);
        upgrade.setIngredient('B', Material.BLAZE_POWDER);
        getServer().addRecipe(upgrade);

        swapKey = new NamespacedKey(this, "single_reroller");
        ShapedRecipe swap = new ShapedRecipe(swapKey, singleReroller());
        swap.shape("DAD", "AEA", "DAD");
        swap.setIngredient('D', Material.DIAMOND);
        swap.setIngredient('A', Material.AMETHYST_SHARD);
        swap.setIngredient('E', Material.ECHO_SHARD);
        getServer().addRecipe(swap);

        repairKey = new NamespacedKey(this, "repairer");
        ShapedRecipe repair = new ShapedRecipe(repairKey, repairer());
        repair.shape(" S ", "SWS", " S ");
        repair.setIngredient('S', Material.SOUL_SOIL);
        repair.setIngredient('W', Material.WITHER_SKELETON_SKULL);
        getServer().addRecipe(repair);
        expanderKey = new NamespacedKey(this, "slot_expander");
        NamespacedKey expandRecipeKey = new NamespacedKey(this, "slot_expander_recipe");
        ShapedRecipe expandRecipe = new ShapedRecipe(expandRecipeKey, slotExpander());
        expandRecipe.shape("D D", " H ", "D D");
        expandRecipe.setIngredient('D', Material.ANCIENT_DEBRIS);
        expandRecipe.setIngredient('H', Material.PLAYER_HEAD);
        getServer().addRecipe(expandRecipe);
        dataFile = new File(getDataFolder(), "data.yml");
        data = YamlConfiguration.loadConfiguration(dataFile);
        levelFile = new File(getDataFolder(), "levels.yml");
        levels = YamlConfiguration.loadConfiguration(levelFile);
        for (String id : data.getKeys(false)) {
            List<Card> hand = new ArrayList<>();
            for (String name : data.getStringList(id)) hand.add(Card.valueOf(name));
            hands.put(UUID.fromString(id), hand);
        }
        getServer().getPluginManager().registerEvents(this, this);
        rules = new Rules(this);
        getServer().getPluginManager().registerEvents(rules, this);
        altars = new Altars(this);
        getServer().getPluginManager().registerEvents(altars, this);
        getServer().getScheduler().runTaskTimer(this,
                () -> getServer().getOnlinePlayers().forEach(this::showHud), 20L, 5L);
        getServer().getScheduler().runTaskTimer(this, this::passives, 20L, 20L);
        Extras extras = new Extras(this);
        getServer().getPluginManager().registerEvents(extras, this);
        getCommand("string").setExecutor(extras);
        getServer().getOnlinePlayers().forEach(this::setup);
        // Remembers roughly the last 5 seconds of positions for TIME
        getServer().getScheduler().runTaskTimer(this, () -> getServer().getOnlinePlayers().forEach(p -> {
            if (p.isDead()) return;
            Deque<Location> trail = history.computeIfAbsent(p.getUniqueId(), id -> new ArrayDeque<>());
            trail.addLast(p.getLocation());
            while (trail.size() > 12) trail.removeFirst();
        }), 0L, 20L);
    }

    @Override
    public void onDisable() {
        if (altars != null) altars.refundAll();
        walls.forEach(b -> b.setType(Material.AIR));
        walls.clear();
        nether.forEach((b, old) -> b.setBlockData(old, false));
        nether.clear();
    }

    // ---------- cooldown display ----------

    private void flash(Player p, Component message) {
        hudPause.put(p.getUniqueId(), System.currentTimeMillis() + 1200);
        p.sendActionBar(message);
    }

    private Component timer(String label, String key) {
        long left = cooldowns.getOrDefault(key, 0L) - System.currentTimeMillis();
        return left > 0
                ? Component.text(label + " " + (left / 1000 + 1) + "s", NamedTextColor.RED)
                : Component.text(label + " Ready", NamedTextColor.GREEN);
    }

    private void showHud(Player p) {
        if (!isDeck(p.getInventory().getItemInMainHand())) return;
        if (hudPause.getOrDefault(p.getUniqueId(), 0L) > System.currentTimeMillis()) return;
        List<Card> h = usable(p);
        if (h.isEmpty()) return;
        Card card = h.get(selected.getOrDefault(p.getUniqueId(), 0) % h.size());
        String key = p.getUniqueId() + ":" + card;
        int level = level(p, card);
        Component gap = Component.text("  |  ", NamedTextColor.DARK_GRAY);

        Component line = Component.text(card + (isCracked(p, card) ? " (cracked)" : " Lv" + level),
                        textColour(card))
                .append(gap).append(timer("1st", key))
                .append(gap).append(level >= 2 ? timer("2nd", key + ":2")
                        : Component.text("2nd Lv2", NamedTextColor.GRAY))
                .append(gap).append(level >= MAX_LEVEL ? timer("Ult", key + ":3")
                        : Component.text("Ult Lv4", NamedTextColor.GRAY));
        long combat = rules.combatSeconds(p);
        if (combat > 0) {
            line = line.append(gap).append(Component.text("Combat " + combat + "s", NamedTextColor.GOLD));
        }
        p.sendActionBar(line);
    }

    // ---------- data and deck item ----------

    private List<Card> hand(Player p) {
        return hands.computeIfAbsent(p.getUniqueId(), id -> {
            List<Card> all = new ArrayList<>(List.of(Card.values()));
            Collections.shuffle(all);
            return new ArrayList<>(all.subList(0, 3));
        });
    }

    private void save() {
        hands.forEach((id, h) -> data.set(id.toString(), h.stream().map(Enum::name).toList()));
        try {
            data.save(dataFile);
            levels.save(levelFile);
        } catch (IOException e) {
            getLogger().severe("Could not save data.yml: " + e.getMessage());
        }
    }

    boolean isDeck(ItemStack item) {
        return item != null && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(deckKey);
    }

    private void setup(Player p) {
        hand(p);
        save();
        p.discoverRecipe(rerollKey);
        p.discoverRecipe(restoreKey);
        p.discoverRecipe(upgradeKey);
        p.discoverRecipe(swapKey);
        p.discoverRecipe(repairKey);
        p.discoverRecipe(new NamespacedKey(this, "slot_expander_recipe"));
        for (ItemStack item : p.getInventory().getContents()) {
            if (isDeck(item)) {
                ItemMeta old = item.getItemMeta();
                old.setItemModel(new NamespacedKey(this, "soul_deck"));
                old.lore(deckLore());
                item.setItemMeta(old);
                return;
            }
        }
        ItemStack deck = new ItemStack(Material.PAPER);
        ItemMeta meta = deck.getItemMeta();
        meta.displayName(Component.text("Soul Deck", NamedTextColor.LIGHT_PURPLE));
        meta.lore(deckLore());
        meta.getPersistentDataContainer().set(deckKey, PersistentDataType.BYTE, (byte) 1);
        meta.setItemModel(new NamespacedKey(this, "soul_deck"));
        deck.setItemMeta(meta);
        if (!p.getInventory().addItem(deck).isEmpty()) {
            msg(p, "Your inventory is full. Make space and rejoin to get your deck.");
        }
    }

    private List<Component> deckLore() {
        return List.of(Component.text("Right-click: use card"),
                Component.text("Sneak + right-click: card menu"),
                Component.text("Level 2, swap hands key: second ability"),
                Component.text("Level 4, sneak + swap hands: special move"));
    }

    private void msg(Player p, String text) {
        p.sendMessage(Component.text("[Soul] " + text, NamedTextColor.LIGHT_PURPLE));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) { setup(e.getPlayer()); }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        getServer().getScheduler().runTask(this, () -> setup(e.getPlayer()));
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent e) {
        if (isDeck(e.getItemDrop().getItemStack())) e.setCancelled(true);
    }

    // ---------- abilities ----------

    @EventHandler
    public void onUse(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || !e.getAction().isRightClick()) return;
        if (isReroller(e.getItem())) {
            e.setCancelled(true);
            reroll(e.getPlayer(), e.getItem());
            return;
        }
        if (has(e.getItem(), restoreKey)) {
            e.setCancelled(true);
            restore(e.getPlayer(), e.getItem());
            return;
        }
        if (has(e.getItem(), upgradeKey)) {
            e.setCancelled(true);
            upgradeCard(e.getPlayer(), e.getItem());
            return;
        }
        if (has(e.getItem(), swapKey)) {
            e.setCancelled(true);
            openMenu(e.getPlayer(), true);
            return;
        }
        if (has(e.getItem(), repairKey)) {
            e.setCancelled(true);
            repairCard(e.getPlayer(), e.getItem());
            return;
        }
        if (has(e.getItem(), expanderKey)) {
            e.setCancelled(true);
            altars.startExpansion(e.getPlayer(), e.getItem());
            return;
        }
        if (!isDeck(e.getItem())) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        List<Card> h = usable(p);
        if (h.isEmpty()) {
            msg(p, "You are blank. Get a kill, a trade or a Soul Reroller.");
            return;
        }
        int i = selected.getOrDefault(p.getUniqueId(), 0) % h.size();
        if (p.isSneaking() && isBedrock(p) && level(p, h.get(i)) >= MAX_LEVEL) {
            if (!isSilenced(p)) {
                rules.endProtectionIfNearPlayers(p);
                useSpecial(p, h.get(i));
            }
            return;
        }
        if (p.isSneaking()) {
            openMenu(p, false);
            return;
        }
        Card card = h.get(i);
        if (isSilenced(p)) return;
        rules.endProtectionIfNearPlayers(p);
        String key = p.getUniqueId() + ":" + card;
        long now = System.currentTimeMillis();
        long left = cooldowns.getOrDefault(key, 0L) - now;
        if (left > 0) {
            flash(p, Component.text(card + " ready in " + (left / 1000 + 1) + "s", NamedTextColor.RED));
            return;
        }
        if (cast(p, card)) {
            startDelay(p);
            cooldowns.put(key, now + cooldownMillis(p, card, "cooldowns." + card.name().toLowerCase()));
            flash(p, Component.text("Used " + card, textColour(card)));
            effects(p, card);
            Vfx.cast(this, p, card);
        }
    }

    // ---------- menu ----------

    private static class Menu implements InventoryHolder {
        Inventory inventory;
        boolean reroll;
        boolean spinning;
        @Override
        public Inventory getInventory() { return inventory; }
    }

    Material icon(Card card) {
        return switch (card) {
            case DASH -> Material.FEATHER;
            case GRAPPLE -> Material.FISHING_ROD;
            case WALL -> Material.TINTED_GLASS;
            case FROST -> Material.SNOWBALL;
            case PULSE -> Material.HEART_OF_THE_SEA;
            case VANISH -> Material.ENDER_EYE;
            case STRENGTH -> Material.BLAZE_POWDER;
            case INFERNO -> Material.MAGMA_CREAM;
            case GRAVITY -> Material.ENDER_PEARL;
            case MIRROR -> Material.GLASS_PANE;
            case THIEF -> Material.TRIPWIRE_HOOK;
            case TIME -> Material.CLOCK;
            case STORM -> Material.LIGHTNING_ROD;
            case SPEED -> Material.SUGAR;
            case BLOOD -> Material.REDSTONE;
            case TIDE -> Material.PRISMARINE_SHARD;
            case NATURE -> Material.VINE;
            case ECHO -> Material.AMETHYST_SHARD;
            case TITAN -> Material.COPPER_BLOCK;
            case HUNTER -> Material.CROSSBOW;
        };
    }

    private void openMenu(Player p, boolean reroll) {
        Menu menu = new Menu();
        menu.reroll = reroll;
        menu.inventory = getServer().createInventory(menu, 18,
                Component.text(reroll ? "Choose a card to reroll" : "Your Soul Cards"));
        List<Card> h = usable(p);
        for (int i = 0; i < h.size(); i++) {
            Card card = h.get(i);
            long left = cooldowns.getOrDefault(p.getUniqueId() + ":" + card, 0L) - System.currentTimeMillis();
            ItemStack item = new ItemStack(icon(card));
            ItemMeta meta = item.getItemMeta();
            meta.displayName(Component.text(card.name() + (isCracked(p, card) ? " (CRACKED)" : " (level " + level(p, card) + ")"), textColour(card)));
            meta.lore(List.of(left > 0
                    ? Component.text("Ready in " + (left / 1000 + 1) + "s", NamedTextColor.RED)
                    : Component.text("Ready", NamedTextColor.GREEN),
                    Component.text("Passive: " + passiveText(card), NamedTextColor.GRAY)));
            meta.setEnchantmentGlintOverride(i == selected.getOrDefault(p.getUniqueId(), 0) % h.size());
            item.setItemMeta(meta);
            menu.inventory.setItem(i, item);
        }
        p.openInventory(menu.inventory);
        p.playSound(p, Sound.ITEM_BOOK_PAGE_TURN, 1f, 1f);
    }

    @EventHandler
    public void onMenuClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Menu menu)) return;
        e.setCancelled(true);
        if (menu.spinning || !(e.getWhoClicked() instanceof Player p)) return;
        int slot = e.getRawSlot();
        if (slot < 0 || slot >= usable(p).size()) return;
        if (menu.reroll) {
            Card chosen = usable(p).get(slot);
            getServer().getScheduler().runTask(this, () -> {
                p.closeInventory();
                rerollOne(p, chosen);
            });
            return;
        }
        selected.put(p.getUniqueId(), slot);
        p.playSound(p, Sound.UI_BUTTON_CLICK, 1f, 1f);
        flash(p, Component.text("Selected: " + usable(p).get(slot), textColour(usable(p).get(slot))));
        getServer().getScheduler().runTask(this, () -> p.closeInventory());
    }

    @EventHandler
    public void onMenuDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Menu) e.setCancelled(true);
    }

    // ---------- slot machine ----------

    // The result is already saved; this only reveals it, one card at a time
    private void spin(Player p, List<Card> result, List<Integer> rolling, String message) {
        Menu menu = new Menu();
        menu.spinning = true;
        menu.inventory = getServer().createInventory(menu, 18, Component.text("Rolling..."));
        int offset = result.size() < 9 ? (9 - result.size()) / 2 : 0;
        for (int i = 0; i < result.size(); i++) {
            menu.inventory.setItem(offset + i, face(result.get(i), false));
        }
        p.openInventory(menu.inventory);

        int[] frame = {0};
        getServer().getScheduler().runTaskTimer(this, task -> {
            // Closing the screen skips the animation
            if (!p.isOnline() || p.getOpenInventory().getTopInventory().getHolder() != menu) {
                task.cancel();
                msg(p, message);
                return;
            }
            int now = frame[0]++;
            boolean done = true;
            for (int k = 0; k < rolling.size(); k++) {
                int i = rolling.get(k);
                int stop = 12 + 7 * k;
                if (now < stop) {
                    Card shown = Card.values()[random.nextInt(Card.values().length)];
                    menu.inventory.setItem(offset + i, face(shown, false));
                    done = false;
                } else if (now == stop) {
                    menu.inventory.setItem(offset + i, face(result.get(i), true));
                    p.playSound(p, Sound.BLOCK_NOTE_BLOCK_BELL, 1f, 1f + 0.1f * k);
                }
            }
            if (!done) {
                p.playSound(p, Sound.UI_BUTTON_CLICK, 0.4f, 1.6f);
                return;
            }
            task.cancel();
            p.playSound(p, Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.2f);
            msg(p, message);
        }, 0L, 2L);
    }

    private ItemStack face(Card card, boolean landed) {
        ItemStack item = new ItemStack(icon(card));
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(card.name(), textColour(card)));
        meta.setEnchantmentGlintOverride(landed);
        item.setItemMeta(meta);
        return item;
    }

    // ---------- particles and sounds ----------

    private void effects(Player p, Card card) {
        World w = p.getWorld();
        Location at = p.getLocation().add(0, 1, 0);
        switch (card) {
            case DASH -> burst(w, at, card, 40, Sound.ENTITY_ENDER_DRAGON_FLAP);
            case GRAPPLE -> burst(w, at, card, 40, Sound.ENTITY_FISHING_BOBBER_RETRIEVE);
            case WALL -> burst(w, at, card, 40, Sound.BLOCK_GLASS_PLACE);
            case FROST -> {
                ring(w, at, card);
                w.playSound(at, Sound.BLOCK_GLASS_BREAK, 1f, 0.6f);
            }
            case PULSE -> {
                ring(w, at, card);
                w.playSound(at, Sound.ENTITY_GENERIC_EXPLODE, 0.7f, 1.4f);
            }
            case VANISH -> burst(w, at, card, 60, Sound.ENTITY_ILLUSIONER_MIRROR_MOVE);
            case STRENGTH -> burst(w, at, card, 60, Sound.ENTITY_RAVAGER_ROAR);
            case INFERNO -> burst(w, at, card, 80, Sound.ITEM_FIRECHARGE_USE);
            case GRAVITY -> burst(w, at, card, 120, Sound.ENTITY_ENDERMAN_TELEPORT);
            case MIRROR -> burst(w, at, card, 40, Sound.BLOCK_AMETHYST_BLOCK_CHIME);
            case THIEF -> burst(w, at, card, 40, Sound.ENTITY_ITEM_PICKUP);
            case TIME -> burst(w, at, card, 60, Sound.BLOCK_BEACON_DEACTIVATE);
            case SPEED -> burst(w, at, card, 60, Sound.ENTITY_BREEZE_WIND_BURST);
            case STORM -> burst(w, at, card, 60, Sound.ENTITY_LIGHTNING_BOLT_THUNDER);
        }
    }

    private void burst(World w, Location at, Card card, int count, Sound sound) {
        w.spawnParticle(Particle.DUST, at, count, 0.4, 0.6, 0.4, 0,
                new Particle.DustOptions(Vfx.colour(card), 1.5f));
        w.playSound(at, sound, 1f, 1f);
    }

    // Circle matching the 6 block ability radius
    private void ring(World w, Location centre, Card card) {
        Particle.DustOptions dust = new Particle.DustOptions(Vfx.colour(card), 1.5f);
        for (int degrees = 0; degrees < 360; degrees += 8) {
            double r = Math.toRadians(degrees);
            w.spawnParticle(Particle.DUST, centre.clone().add(Math.cos(r) * 6, 0, Math.sin(r) * 6),
                    2, 0, 0, 0, 0, dust);
        }
    }

    private TextColor textColour(Card card) {
        // VANISH's smoke grey is too dark to read
        return TextColor.color(card == Card.VANISH ? 0x9A9AAD : Vfx.colour(card).asRGB());
    }

    private boolean cast(Player p, Card card) {
        int extra = level(p, card) - 1;
        switch (card) {
            case DASH -> p.setVelocity(p.getLocation().getDirection().multiply(1.6 + 0.3 * extra).setY(0.3));
            case GRAPPLE -> {
                Block target = p.getTargetBlockExact(30 + 10 * extra);
                if (target == null) {
                    msg(p, "Nothing in range to grapple.");
                    return false;
                }
                Vector pull = target.getLocation().add(0.5, 1, 0.5).toVector()
                        .subtract(p.getLocation().toVector());
                p.setVelocity(pull.normalize().multiply(1.8 + 0.2 * extra).add(new Vector(0, 0.3, 0)));
            }
            case WALL -> {
                Vector forward = p.getLocation().getDirection().setY(0);
                if (forward.lengthSquared() < 0.01) return false;
                forward.normalize();
                Vector side = new Vector(-forward.getZ(), 0, forward.getX());
                List<Block> placed = new ArrayList<>();
                for (int x = -1; x <= 1; x++) {
                    for (int y = 0; y < 3; y++) {
                        Block b = p.getLocation().add(forward.clone().multiply(2))
                                .add(side.clone().multiply(x)).add(0, y, 0).getBlock();
                        if (b.getType().isAir()) {
                            b.setType(Material.TINTED_GLASS);
                            placed.add(b);
                            walls.add(b);
                        }
                    }
                }
                if (placed.isEmpty()) return false;
                getServer().getScheduler().runTaskLater(this, () -> placed.forEach(b -> {
                    if (walls.remove(b)) b.setType(Material.AIR);
                }), 100L + 60L * extra);
            }
            case FROST -> nearby(p).forEach(t ->
                    t.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 80 + 40 * extra, 2)));
            case PULSE -> nearby(p).forEach(t -> {
                Vector away = t.getLocation().toVector().subtract(p.getLocation().toVector()).setY(0);
                if (away.lengthSquared() < 0.01) away = new Vector(1, 0, 0);
                t.setVelocity(away.normalize().multiply(1.4 + 0.4 * extra).setY(0.5));
            });
            case VANISH -> p.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 100 + 60 * extra, 0));
            case STRENGTH -> p.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 300 + 100 * extra / 3, 1));
            case INFERNO -> {
                flameLance(p, extra);
                netherfy(p);
            }
            case MIRROR -> mirrors.put(p.getUniqueId(), System.currentTimeMillis() + 5000 + 2000L * extra);
            case THIEF -> { return borrow(p); }
            case TIME -> { return rewind(p); }
            case STORM -> { return storm(p); }
            case GRAVITY -> pull(p, 10 + 3 * extra);
            case SPEED -> { return blitz(p, 14 + 2 * extra); }
            case BLOOD -> bloodHealNext.add(p.getUniqueId());
            case TIDE -> tideWave(p, 6 + extra);
            case NATURE -> rootTarget(p, 40 + 10 * extra);
            case ECHO -> echoDecoy(p);
            case TITAN -> titanSlam(p, 6 + extra);
            case HUNTER -> hunterMarkArrow(p);
        }
        return true;
    }

    // ---------- secondary abilities (swap hands key) ----------

    @EventHandler
    public void onSwap(PlayerSwapHandItemsEvent e) {
        Player p = e.getPlayer();
        if (!isDeck(p.getInventory().getItemInMainHand())) return;
        e.setCancelled(true);
        List<Card> h = usable(p);
        if (h.isEmpty()) return;
        Card card = h.get(selected.getOrDefault(p.getUniqueId(), 0) % h.size());
        if (level(p, card) < 2) {
            flash(p, Component.text("Second ability unlocks at level 2", NamedTextColor.RED));
            return;
        }
        if (isSilenced(p)) return;
        rules.endProtectionIfNearPlayers(p);
        if (p.isSneaking() && level(p, card) >= MAX_LEVEL) {
            useSpecial(p, card);
            return;
        }
        useSecondary(p, card);
    }

    // Floodgate gives Bedrock players UUIDs that start with zeros
    private boolean isBedrock(Player p) {
        return p.getUniqueId().getMostSignificantBits() == 0L;
    }

    // Bedrock only: crouch twice quickly while holding the deck
    @EventHandler
    public void onDoubleCrouch(PlayerToggleSneakEvent e) {
        Player p = e.getPlayer();
        if (!e.isSneaking() || !isBedrock(p) || !isDeck(p.getInventory().getItemInMainHand())) return;
        long now = System.currentTimeMillis();
        Long previous = lastCrouch.put(p.getUniqueId(), now);
        if (previous == null || now - previous > 600) return;
        lastCrouch.remove(p.getUniqueId());
        List<Card> h = usable(p);
        if (h.isEmpty()) return;
        Card card = h.get(selected.getOrDefault(p.getUniqueId(), 0) % h.size());
        if (level(p, card) < 2) {
            flash(p, Component.text("Second ability unlocks at level 2", NamedTextColor.RED));
            return;
        }
        if (isSilenced(p)) return;
        rules.endProtectionIfNearPlayers(p);
        useSecondary(p, card);
    }

    private void useSecondary(Player p, Card card) {
        String key = p.getUniqueId() + ":" + card + ":2";
        long now = System.currentTimeMillis();
        long left = cooldowns.getOrDefault(key, 0L) - now;
        if (left > 0) {
            flash(p, Component.text("Second ability ready in " + (left / 1000 + 1) + "s",
                    NamedTextColor.RED));
            return;
        }
        if (!secondary(p, card)) return;
        startDelay(p);
        cooldowns.put(key, now + cooldownMillis(p, card, "secondary-cooldown"));
        burst(p.getWorld(), p.getLocation().add(0, 1, 0), card, 40, Sound.ENTITY_EVOKER_CAST_SPELL);
        Vfx.spiral(this, p, card);
        flash(p, Component.text("Used " + card + " second ability", textColour(card)));
    }

    private boolean secondary(Player p, Card card) {
        switch (card) {
            case DASH -> p.setVelocity(p.getVelocity().setY(1.3));
            case GRAPPLE -> {
                LivingEntity t = aimed(p);
                if (t == null) return false;
                Vector in = p.getLocation().toVector().subtract(t.getLocation().toVector());
                t.setVelocity(in.normalize().multiply(1.6).setY(0.4));
            }
            case WALL -> platform(p);
            case FROST -> {
                LivingEntity t = aimed(p);
                if (t == null) return false;
                t.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, 4));
                t.setFreezeTicks(t.getMaxFreezeTicks());
            }
            case PULSE -> nearby(p).forEach(t -> t.setVelocity(new Vector(0, 1.2, 0)));
            case VANISH -> {
                LivingEntity t = aimed(p);
                if (t == null) return false;
                Location behind = t.getLocation().subtract(t.getLocation().getDirection().setY(0).multiply(1.5));
                boolean clear = behind.getBlock().isPassable() && behind.clone().add(0, 1, 0).getBlock().isPassable();
                p.teleport(clear ? behind : t.getLocation());
            }
            case STRENGTH -> nearby(p).forEach(t ->
                    t.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 120, 0)));
            case INFERNO -> nearby(p).forEach(t -> {
                strike(t, 4, p);
                t.setFireTicks(100);
            });
            case GRAVITY -> {
                for (Entity t : p.getNearbyEntities(10, 10, 10)) {
                    if (t instanceof ArmorStand || t instanceof Hanging || t instanceof Display
                            || t instanceof AbstractVillager) continue;
                    Vector away = t.getLocation().toVector().subtract(p.getLocation().toVector()).setY(0);
                    if (away.lengthSquared() < 0.01) away = new Vector(1, 0, 0);
                    t.setVelocity(away.normalize().multiply(1.4).setY(0.4));
                }
            }
            case MIRROR -> p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 120, 0));
            case THIEF -> {
                LivingEntity t = aimed(p);
                if (t == null) return false;
                if (t instanceof Player other) msg(p, other.getName() + " holds " + hand(other));
                t.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 200, 0));
            }
            case TIME -> p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 100, 2));
            case SPEED -> {
                buff(p, PotionEffectType.JUMP_BOOST, 160, 1);
                buff(p, PotionEffectType.HASTE, 160, 1);
            }
            case STORM -> nearby(p).forEach(t -> {
                t.getWorld().strikeLightningEffect(t.getLocation());
                strike(t, 4, p);
            });
            case BLOOD -> {
                if (p.getHealth() <= 4) return false;
                p.setHealth(p.getHealth() - 4);
                p.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 120, 1));
            }
            case TIDE -> tideBubble(p);
            case NATURE -> thornPatch(p);
            case ECHO -> echoMark(p);
            case TITAN -> titanThrow(p);
            case HUNTER -> hunterTrap(p);
        }
        return true;
    }

    // ---------- level 4 special moves ----------

    private void startDelay(Player p) {
        nextAbility.put(p.getUniqueId(), System.currentTimeMillis() + 3000);
    }

    // Also covers the shared delay between any two abilities
    private boolean isSilenced(Player p) {
        long wait = nextAbility.getOrDefault(p.getUniqueId(), 0L) - System.currentTimeMillis();
        if (wait > 0) {
            flash(p, Component.text("Wait " + (wait / 1000 + 1) + "s before another ability",
                    NamedTextColor.RED));
            return true;
        }
        if (silenced.getOrDefault(p.getUniqueId(), 0L) < System.currentTimeMillis()) return false;
        flash(p, Component.text("Your cards are silenced!", NamedTextColor.RED));
        return true;
    }

    private void useSpecial(Player p, Card card) {
        String key = p.getUniqueId() + ":" + card + ":3";
        long now = System.currentTimeMillis();
        long left = cooldowns.getOrDefault(key, 0L) - now;
        if (left > 0) {
            flash(p, Component.text("Special move ready in " + (left / 1000 + 1) + "s",
                    NamedTextColor.RED));
            return;
        }
        if (!special(p, card)) return;
        startDelay(p);
        cooldowns.put(key, now + getConfig().getLong("special-cooldown") * 1000);
        burst(p.getWorld(), p.getLocation().add(0, 1, 0), card, 100, Sound.ENTITY_WITHER_SPAWN);
        Vfx.special(this, p, card);
        flash(p, Component.text("SPECIAL: " + card, textColour(card)));
    }

    private boolean special(Player p, Card card) {
        switch (card) {
            case DASH -> {
                Vector look = p.getLocation().getDirection();
                Set<LivingEntity> path = new HashSet<>();
                for (int i = 1; i <= 8; i++) {
                    Location point = p.getLocation().add(look.clone().multiply(i));
                    for (Entity t : p.getWorld().getNearbyEntities(point, 1.5, 1.5, 1.5)) {
                        if (t != p && isTarget(t)) path.add((LivingEntity) t);
                    }
                }
                path.forEach(t -> strike(t, 6, p));
                p.setVelocity(look.clone().multiply(2.8));
            }
            case GRAPPLE -> within(p, 12).forEach(t -> t.setVelocity(p.getLocation().toVector()
                    .subtract(t.getLocation().toVector()).normalize().multiply(1.8).setY(0.4)));
            case WALL -> {
                LivingEntity t = aimed(p);
                if (t == null) return false;
                prison(t.getLocation());
            }
            case FROST -> within(p, 10).forEach(t -> {
                t.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 100, 4));
                t.setFreezeTicks(t.getMaxFreezeTicks());
                strike(t, 4, p);
            });
            case PULSE -> within(p, 7).forEach(t -> {
                strike(t, 8, p);
                t.setVelocity(new Vector(0, 1.4, 0));
            });
            case VANISH -> {
                buff(p, PotionEffectType.INVISIBILITY, 160, 0);
                buff(p, PotionEffectType.SPEED, 160, 2);
                buff(p, PotionEffectType.RESISTANCE, 160, 0);
            }
            case STRENGTH -> {
                buff(p, PotionEffectType.STRENGTH, 160, 2);
                buff(p, PotionEffectType.SPEED, 160, 1);
                buff(p, PotionEffectType.RESISTANCE, 160, 0);
                buff(p, PotionEffectType.REGENERATION, 160, 1);
            }
            case INFERNO -> within(p, 8).forEach(t -> {
                strike(t, 6, p);
                t.setFireTicks(160);
                t.setVelocity(new Vector(0, 0.8, 0));
            });
            case GRAVITY -> blackHole(p);
            case SPEED -> overdrive(p);
            case BLOOD -> bloodDrain(p);
            case TIDE -> whirlpool(p);
            case NATURE -> natureRing(p);
            case ECHO -> echoStrikes.put(p.getUniqueId(), 3);
            case TITAN -> titanForm(p);
            case HUNTER -> hunterVolley(p);
            case MIRROR -> buff(p, PotionEffectType.ABSORPTION, 200, 3);
            case THIEF -> {
                LivingEntity t = aimed(p);
                if (t == null) return false;
                if (t instanceof Player other) {
                    silenced.put(other.getUniqueId(), System.currentTimeMillis() + 10000);
                    msg(other, p.getName() + " silenced your cards for 10 seconds.");
                } else {
                    buff(t, PotionEffectType.WEAKNESS, 200, 1);
                }
            }
            case TIME -> within(p, 8).forEach(t -> {
                buff(t, PotionEffectType.SLOWNESS, 60, 6);
                buff(t, PotionEffectType.WEAKNESS, 60, 1);
                buff(t, PotionEffectType.MINING_FATIGUE, 60, 2);
            });
            case STORM -> {
                for (int wave = 0; wave < 3; wave++) {
                    getServer().getScheduler().runTaskLater(this, () -> {
                        if (!p.isOnline() || p.isDead()) return;
                        within(p, 10).forEach(t -> {
                            t.getWorld().strikeLightningEffect(t.getLocation());
                            strike(t, 5, p);
                        });
                    }, wave * 20L);
                }
            }
        }
        return true;
    }

    private void tideWave(Player p, int power) {
        Vector forward = p.getLocation().getDirection().setY(0).normalize();
        for (LivingEntity target : within(p, 7)) {
            Vector push = target.getLocation().toVector().subtract(p.getLocation().toVector()).setY(0.35);
            target.setVelocity(push.normalize().multiply(0.65 + power * 0.08));
            target.setFireTicks(0);
        }
        p.getWorld().spawnParticle(Particle.SPLASH, p.getLocation().add(forward.multiply(2)).add(0, 1, 0),
                100, 2.5, 0.6, 2.5, 0.15);
    }

    private void tideBubble(Player p) {
        LivingEntity target = aimed(p);
        if (target == null) return;
        target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 100, 2));
        rootedUntil.put(target.getUniqueId(), System.currentTimeMillis() + 5000);
        Location centre = target.getLocation().clone();
        getServer().getScheduler().runTaskTimer(this, new java.util.function.Consumer<org.bukkit.scheduler.BukkitTask>() {
            int ticks;
            @Override public void accept(org.bukkit.scheduler.BukkitTask task) {
            if (!target.isValid() || target.isDead() || ticks++ >= 20) { task.cancel(); return; }
            target.getWorld().spawnParticle(Particle.BUBBLE, target.getLocation().add(0, 1, 0), 16,
                    0.45, 0.7, 0.45, 0.02);
            target.getWorld().spawnParticle(Particle.SPLASH, centre, 8, 0.4, 0.8, 0.4, 0.01);
            }
        }, 0L, 5L);
    }

    private void whirlpool(Player p) {
        Location centre = p.getLocation().clone();
        getServer().getScheduler().runTaskTimer(this, new java.util.function.Consumer<org.bukkit.scheduler.BukkitTask>() {
            int ticks;
            @Override public void accept(org.bukkit.scheduler.BukkitTask task) {
                if (ticks++ >= 60 || !p.isOnline()) { task.cancel(); return; }
                for (LivingEntity target : withinAt(centre, 12)) {
                    Vector pull = centre.toVector().subtract(target.getLocation().toVector());
                    target.setVelocity(pull.normalize().multiply(0.35).setY(0.12));
                    target.getWorld().spawnParticle(Particle.SPLASH, target.getLocation().add(0, 1, 0), 4,
                            0.3, 0.4, 0.3, 0.01);
                }
                centre.getWorld().spawnParticle(Particle.SPLASH, centre, 30, 3, 0.2, 3, 0.02);
            }
        }, 0L, 2L);
    }

    private List<LivingEntity> withinAt(Location centre, int radius) {
        List<LivingEntity> found = new ArrayList<>();
        for (Entity entity : centre.getWorld().getNearbyEntities(centre, radius, radius, radius))
            if (entity instanceof LivingEntity living && living.getLocation().distanceSquared(centre) <= radius * radius)
                found.add(living);
        return found;
    }

    private void rootTarget(Player p, int ticks) {
        LivingEntity target = aimed(p);
        if (target == null) return;
        target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, 10));
        rootedUntil.put(target.getUniqueId(), System.currentTimeMillis() + ticks * 50L);
        target.setVelocity(new Vector(0, Math.min(0.1, target.getVelocity().getY()), 0));
        target.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, target.getLocation(), 20, 0.7, 0.2, 0.7, 0.01);
    }

    private void thornPatch(Player p) {
        Location centre = p.getLocation().getBlock().getLocation();
        getServer().getScheduler().runTaskTimer(this, new java.util.function.Consumer<org.bukkit.scheduler.BukkitTask>() {
            int ticks;
            @Override public void accept(org.bukkit.scheduler.BukkitTask task) {
                if (ticks++ >= 100) { task.cancel(); return; }
                centre.getWorld().spawnParticle(Particle.DAMAGE_INDICATOR, centre.clone().add(0.5, 0.2, 0.5),
                        8, 2, 0.1, 2, 0);
                if (ticks % 10 == 0) for (LivingEntity target : withinAt(centre, 3))
                    if (!(target instanceof Player owner && owner.equals(p))
                            && target.getLocation().distanceSquared(centre) < 9) target.damage(1, p);
            }
        }, 0L, 2L);
    }

    private void natureRing(Player p) {
        for (LivingEntity target : within(p, 7)) {
            target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 100, 8));
            rootedUntil.put(target.getUniqueId(), System.currentTimeMillis() + 5000);
            target.setVelocity(new Vector(0, 0, 0));
        }
        p.setHealth(Math.min(p.getMaxHealth(), p.getHealth() + 4));
        p.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, p.getLocation(), 100, 4, 1, 4, 0.02);
    }

    private void echoDecoy(Player p) {
        ArmorStand decoy = p.getWorld().spawn(p.getLocation(), ArmorStand.class, stand -> {
            stand.setVisible(true); stand.setArms(true); stand.setBasePlate(false); stand.setCustomName(p.getName());
            stand.setCustomNameVisible(true);
            var equipment = stand.getEquipment();
            equipment.setHelmet(p.getInventory().getHelmet() == null ? new ItemStack(Material.PLAYER_HEAD)
                    : p.getInventory().getHelmet().clone());
            equipment.setChestplate(p.getInventory().getChestplate() == null ? null : p.getInventory().getChestplate().clone());
            equipment.setLeggings(p.getInventory().getLeggings() == null ? null : p.getInventory().getLeggings().clone());
            equipment.setBoots(p.getInventory().getBoots() == null ? null : p.getInventory().getBoots().clone());
            equipment.setItemInMainHand(p.getInventory().getItemInMainHand().clone());
            stand.setPersistent(false);
        });
        p.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 60, 0));
        getServer().getScheduler().runTaskLater(this, decoy::remove, 60L);
    }

    private void echoMark(Player p) {
        UUID id = p.getUniqueId();
        Location mark = echoMarks.remove(id);
        if (mark == null) {
            echoMarks.put(id, p.getLocation().clone());
            msg(p, "Echo marked this spot. Use your second ability again to return.");
        } else if (mark.getWorld().equals(p.getWorld())) {
            p.teleport(mark);
            msg(p, "Echo returned you to your mark.");
        } else msg(p, "Your Echo mark is in another world.");
    }

    private void titanSlam(Player p, int radius) {
        for (LivingEntity target : within(p, radius)) {
            Vector away = target.getLocation().toVector().subtract(p.getLocation().toVector());
            target.setVelocity(away.normalize().multiply(1.1).setY(1.0));
        }
        p.getWorld().spawnParticle(Particle.BLOCK, p.getLocation(), 80, 3, 0.2, 3, 0.2,
                Material.COBBLESTONE.createBlockData());
    }

    private void titanThrow(Player p) {
        LivingEntity target = aimed(p);
        if (target == null) return;
        Vector throwTo = p.getLocation().getDirection().normalize().multiply(2.2).setY(1.2);
        target.setVelocity(throwTo);
    }

    private void titanForm(Player p) {
        var scale = p.getAttribute(org.bukkit.attribute.Attribute.SCALE);
        var maxHealth = p.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
        if (scale == null || maxHealth == null) return;
        double oldScale = scale.getBaseValue(), oldMax = maxHealth.getBaseValue();
        scale.setBaseValue(2.0);
        maxHealth.setBaseValue(oldMax + 20);
        p.setHealth(Math.min(maxHealth.getValue(), p.getHealth() + 20));
        getServer().getScheduler().runTaskLater(this, () -> {
            if (!p.isOnline()) return;
            scale.setBaseValue(oldScale); maxHealth.setBaseValue(oldMax);
            p.setHealth(Math.min(p.getHealth(), oldMax));
        }, 200L);
    }

    private void hunterMarkArrow(Player p) {
        hunterArrows.add(p.getUniqueId());
        msg(p, "Your next arrow will seek its target.");
    }

    private void hunterTrap(Player p) {
        Location at = p.getLocation().getBlock().getLocation();
        getServer().getScheduler().runTaskTimer(this, new java.util.function.Consumer<org.bukkit.scheduler.BukkitTask>() {
            int ticks;
            @Override public void accept(org.bukkit.scheduler.BukkitTask task) {
                if (ticks++ >= 600) { task.cancel(); return; }
                for (Entity entity : at.getWorld().getNearbyEntities(at, 1.5, 1.5, 1.5)) {
                    if (entity instanceof Player target && !target.equals(p)) {
                        target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 80, 2));
                        target.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 60, 0));
                        at.getWorld().spawnParticle(Particle.CRIT, target.getLocation(), 20, 0.4, 0.5, 0.4, 0.1);
                        task.cancel(); return;
                    }
                }
            }
        }, 0L, 2L);
    }

    private void hunterVolley(Player p) {
        Location target = p.getEyeLocation().add(p.getLocation().getDirection().multiply(18));
        for (int i = 0; i < 24; i++) {
            final int delay = i * 2;
            getServer().getScheduler().runTaskLater(this, () -> {
                Location start = target.clone().add(random.nextDouble() * 10 - 5, 18,
                        random.nextDouble() * 10 - 5);
                Arrow arrow = p.getWorld().spawnArrow(start, new Vector(0, -1, 0), 2.2f, 0.2f);
                arrow.setShooter(p);
                arrow.setDamage(5);
            }, delay);
        }
    }

    private void bloodDrain(Player p) {
        getServer().getScheduler().runTaskTimer(this, new java.util.function.Consumer<org.bukkit.scheduler.BukkitTask>() {
            int ticks;
            @Override public void accept(org.bukkit.scheduler.BukkitTask task) {
                if (ticks++ >= 30 || !p.isOnline()) { task.cancel(); return; }
                for (LivingEntity target : within(p, 8)) {
                    if (target.equals(p)) continue;
                    double before = target.getHealth();
                    target.damage(1, p);
                    double lost = Math.max(0, before - target.getHealth());
                    if (lost > 0) p.setHealth(Math.min(p.getMaxHealth(), p.getHealth() + lost * 0.5));
                    p.getWorld().spawnParticle(Particle.DAMAGE_INDICATOR, target.getLocation().add(0, 1, 0),
                            3, 0.3, 0.4, 0.3, 0);
                }
            }
        }, 0L, 2L);
    }

    // SPEED first move: rush to the enemy you are looking at and hit them
    private boolean blitz(Player p, int range) {
        if (!(p.getTargetEntity(range) instanceof LivingEntity t) || !isTarget(t)) {
            msg(p, "Look at a player or mob within " + range + " blocks.");
            return false;
        }
        Location from = p.getLocation();
        Vector gap = t.getLocation().toVector().subtract(from.toVector());
        Vector back = gap.clone().setY(0);
        if (back.lengthSquared() > 0.01) back.normalize().multiply(1.5);
        Location to = t.getLocation().subtract(back).setDirection(from.getDirection());
        if (!to.getBlock().isPassable() || !to.clone().add(0, 1, 0).getBlock().isPassable()) {
            to = t.getLocation().setDirection(from.getDirection());
        }
        Particle.DustOptions dust = new Particle.DustOptions(Vfx.colour(Card.SPEED), 1.5f);
        double length = from.distance(to);
        Vector line = to.toVector().subtract(from.toVector());
        for (double d = 0; d < length; d += 0.5) {
            p.getWorld().spawnParticle(Particle.DUST,
                    from.clone().add(line.clone().multiply(d / length)).add(0, 1, 0), 4, 0.15, 0.3, 0.15, 0, dust);
        }
        p.teleport(to);
        strike(t, 4, p);
        t.setVelocity(new Vector(0, 0.6, 0));
        return true;
    }

    // SPEED ultimate: Speed IV for 10s, and anyone you run past is hit once
    private void overdrive(Player p) {
        buff(p, PotionEffectType.SPEED, 200, 3);
        Set<LivingEntity> hit = new HashSet<>();
        int[] step = {0};
        getServer().getScheduler().runTaskTimer(this, task -> {
            if (step[0]++ >= 100 || !p.isOnline() || p.isDead()) {
                task.cancel();
                return;
            }
            p.getWorld().spawnParticle(Particle.DUST, p.getLocation().add(0, 0.8, 0), 10, 0.25, 0.5, 0.25, 0,
                    new Particle.DustOptions(Vfx.colour(Card.SPEED), 1.5f));
            for (LivingEntity t : within(p, 2)) {
                if (!hit.add(t)) continue;
                strike(t, 4, p);
                buff(t, PotionEffectType.SLOWNESS, 60, 1);
                p.getWorld().playSound(t.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1f, 1.5f);
            }
        }, 0L, 2L);
    }

    // ---------- passives (from the equipped card) ----------

    private Card equipped(Player p) {
        List<Card> h = usable(p);
        return h.isEmpty() ? null : h.get(selected.getOrDefault(p.getUniqueId(), 0) % h.size());
    }

    private String passiveText(Card card) {
        return switch (card) {
            case DASH -> "15% chance to dodge a melee hit";
            case GRAPPLE -> "No fall damage";
            case WALL -> "25% less projectile damage";
            case FROST -> "Water freezes under your feet";
            case PULSE -> "Water Breathing";
            case VANISH -> "Mobs ignore you while sneaking";
            case STRENGTH -> "+1 melee damage";
            case INFERNO -> "Fire Resistance";
            case GRAVITY -> "Slow Falling while sneaking";
            case MIRROR -> "Attackers take half a heart back";
            case THIEF -> "Night Vision";
            case TIME -> "Haste I";
            case STORM -> "Every 5th melee hit does +1 heart";
            case SPEED -> "Sprint without being hit to build up to Speed III";
            case BLOOD -> "Heal half a heart on every 4th melee hit";
            case TIDE -> "Swim much faster";
            case NATURE -> "Regenerate slowly while standing on grass";
            case ECHO -> "Nearby sneaking players briefly glow";
            case TITAN -> "Take much less knockback";
            case HUNTER -> "Players you shoot glow for 3 seconds";
        };
    }

    private void passives() {
        for (Player p : getServer().getOnlinePlayers()) {
            Card card = p.isDead() ? null : equipped(p);
            if (card != Card.SPEED || !p.isSprinting()) running.remove(p.getUniqueId());
            if (card == null) continue;
            switch (card) {
                case PULSE -> passive(p, PotionEffectType.WATER_BREATHING, 40);
                case INFERNO -> passive(p, PotionEffectType.FIRE_RESISTANCE, 40);
                case GRAVITY -> {
                    if (p.isSneaking()) passive(p, PotionEffectType.SLOW_FALLING, 30);
                }
                case THIEF -> passive(p, PotionEffectType.NIGHT_VISION, 300);
                case TIME -> passive(p, PotionEffectType.HASTE, 40);
                case SPEED -> momentum(p);
                case TIDE -> { if (p.isInWater()) passive(p, PotionEffectType.DOLPHINS_GRACE, 40); }
                case NATURE -> { if (p.getLocation().subtract(0, 1, 0).getBlock().getType() == Material.GRASS_BLOCK)
                    passive(p, PotionEffectType.REGENERATION, 60); }
                case ECHO -> p.getNearbyEntities(8, 8, 8).stream()
                        .filter(entity -> entity instanceof Player other && other.isSneaking())
                        .forEach(entity -> ((LivingEntity) entity).addPotionEffect(
                                new PotionEffect(PotionEffectType.GLOWING, 30, 0, true, false, false)));
                default -> { }
            }
        }
    }

    private void passive(Player p, PotionEffectType type, int ticks) {
        p.addPotionEffect(new PotionEffect(type, ticks, 0, true, false, true));
    }

    private final Map<UUID, Integer> stormHits = new HashMap<>();
    private final Map<UUID, Integer> bloodHits = new HashMap<>();
    private final Set<UUID> bloodHealNext = new HashSet<>();
    private final Map<UUID, Integer> echoStrikes = new HashMap<>();
    private final Map<UUID, Location> echoMarks = new HashMap<>();
    private final Set<UUID> hunterArrows = new HashSet<>();
    private final Map<UUID, Long> rootedUntil = new HashMap<>();

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGH)
    public void onRootedMove(PlayerMoveEvent e) {
        if (e.getTo() == null || (e.getFrom().getX() == e.getTo().getX()
                && e.getFrom().getY() == e.getTo().getY() && e.getFrom().getZ() == e.getTo().getZ())) return;
        UUID id = e.getPlayer().getUniqueId();
        Long until = rootedUntil.get(id);
        if (until == null) return;
        if (until <= System.currentTimeMillis()) { rootedUntil.remove(id); return; }
        e.setTo(e.getFrom());
    }

    @EventHandler(ignoreCancelled = true)
    public void onPassiveDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        Card card = equipped(p);
        if (card == Card.GRAPPLE && e.getCause() == EntityDamageEvent.DamageCause.FALL) e.setCancelled(true);
        if (card == Card.WALL && e.getCause() == EntityDamageEvent.DamageCause.PROJECTILE) {
            e.setDamage(e.getDamage() * 0.75);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onTitanKnockback(org.bukkit.event.entity.EntityKnockbackEvent e) {
        if (e.getEntity() instanceof Player p && equipped(p) == Card.TITAN)
            e.setKnockback(e.getKnockback().multiply(0.25));
    }

    @EventHandler(ignoreCancelled = true)
    public void onHunterArrow(org.bukkit.event.entity.ProjectileLaunchEvent e) {
        if (!(e.getEntity() instanceof Arrow arrow) || !(arrow.getShooter() instanceof Player p)
                || equipped(p) != Card.HUNTER) return;
        LivingEntity target = aimed(p);
        if (hunterArrows.remove(p.getUniqueId()) && target != null) {
            getServer().getScheduler().runTaskTimer(this, task -> {
                if (!arrow.isValid() || arrow.isOnGround() || !target.isValid() || target.isDead()) {
                    task.cancel(); return;
                }
                Vector direction = target.getEyeLocation().toVector().subtract(arrow.getLocation().toVector())
                        .normalize().multiply(Math.max(arrow.getVelocity().length(), 1.2));
                arrow.setVelocity(direction);
            }, 1L, 1L);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onHunterHit(org.bukkit.event.entity.ProjectileHitEvent e) {
        if (e.getHitEntity() instanceof Player target && e.getEntity().getShooter() instanceof Player hunter
                && equipped(hunter) == Card.HUNTER)
            target.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 60, 0));
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGH)
    public void onPassiveMelee(EntityDamageByEntityEvent e) {
        if (e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        if (!(e.getDamager() instanceof LivingEntity attacker)) return;
        if (e.getEntity() == striking) return; // card moves are not melee hits
        if (e.getEntity() instanceof Player dodger && equipped(dodger) == Card.DASH && random.nextInt(100) < 15) {
            e.setCancelled(true);
            burst(dodger.getWorld(), dodger.getLocation().add(0, 1, 0), Card.DASH, 20,
                    Sound.ENTITY_PLAYER_ATTACK_NODAMAGE);
            flash(dodger, Component.text("Dodged!", textColour(Card.DASH)));
            return;
        }
        if (attacker instanceof Player p) {
            Card card = equipped(p);
            if (card == Card.STRENGTH) e.setDamage(e.getDamage() + 1);
            if (card == Card.STORM && stormHits.merge(p.getUniqueId(), 1, Integer::sum) % 5 == 0) {
                e.setDamage(e.getDamage() + 2);
                e.getEntity().getWorld().strikeLightningEffect(e.getEntity().getLocation());
            }
            if (card == Card.BLOOD && bloodHits.merge(p.getUniqueId(), 1, Integer::sum) % 4 == 0)
                p.setHealth(Math.min(p.getMaxHealth(), p.getHealth() + 1));
            if (card == Card.BLOOD && bloodHealNext.remove(p.getUniqueId()))
                p.setHealth(Math.min(p.getMaxHealth(), p.getHealth() + 4));
            if (card == Card.ECHO && echoStrikes.getOrDefault(p.getUniqueId(), 0) > 0) {
                echoStrikes.compute(p.getUniqueId(), (id, left) -> Math.max(0, left - 1));
                LivingEntity target = (LivingEntity) e.getEntity();
                double damage = e.getDamage();
                getServer().getScheduler().runTaskLater(this, () -> strike(target, damage, p), 2L);
            }
        }
        if (e.getEntity() instanceof Player victim) {
            Card card = equipped(victim);
            if (card == Card.MIRROR) getServer().getScheduler().runTask(this, () -> attacker.damage(1));
        }
    }

    // SPEED: seconds spent sprinting without being hit
    private final Map<UUID, Integer> running = new HashMap<>();

    // Speed I after 3 seconds, II after 8, III after 15
    private void momentum(Player p) {
        if (!p.isSprinting()) return;
        int seconds = running.merge(p.getUniqueId(), 1, Integer::sum);
        if (seconds < 3) return;
        int amplifier = seconds >= 15 ? 2 : seconds >= 8 ? 1 : 0;
        p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 40, amplifier, true, false, true));
        if (seconds == 3 || seconds == 8 || seconds == 15) {
            flash(p, Component.text("Momentum " + "I".repeat(amplifier + 1), textColour(Card.SPEED)));
            p.playSound(p, Sound.BLOCK_NOTE_BLOCK_BELL, 0.6f, 1f + 0.4f * amplifier);
        }
    }

    // Any hit from a player or mob resets the build-up
    @EventHandler(ignoreCancelled = true, priority = EventPriority.MONITOR)
    public void onMomentumLost(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player p) || running.remove(p.getUniqueId()) == null) return;
        PotionEffect speed = p.getPotionEffect(PotionEffectType.SPEED);
        // Only removes the passive's own effect, not speed from a move or potion
        if (speed != null && speed.isAmbient() && !speed.hasParticles()) {
            p.removePotionEffect(PotionEffectType.SPEED);
        }
    }

    // FROST: water freezes into melting ice around your feet
    @EventHandler(ignoreCancelled = true)
    public void onFrostWalk(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        if (!e.hasChangedBlock() || p.isInWater() || p.isFlying() || p.isGliding()
                || p.isInsideVehicle() || equipped(p) != Card.FROST) return;
        Block below = e.getTo().getBlock().getRelative(0, -1, 0);
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                if (x * x + z * z > 5) continue;
                Block b = below.getRelative(x, 0, z);
                if (b.getType() == Material.WATER && b.getRelative(0, 1, 0).getType().isAir()
                        && b.getBlockData() instanceof org.bukkit.block.data.Levelled water
                        && water.getLevel() == 0) {
                    b.setType(Material.FROSTED_ICE);
                }
            }
        }
    }

    // INFERNO: a jet of fire that burns everything in a line, stopped by walls
    private void flameLance(Player p, int extra) {
        Vector look = p.getEyeLocation().getDirection();
        Particle.DustOptions dust = new Particle.DustOptions(Vfx.colour(Card.INFERNO), 1.8f);
        Set<LivingEntity> hit = new HashSet<>();
        for (int i = 1; i <= 12 + 2 * extra; i++) {
            Location point = p.getEyeLocation().add(look.clone().multiply(i));
            if (!point.getBlock().isPassable()) break;
            p.getWorld().spawnParticle(Particle.DUST, point, 12, 0.3, 0.3, 0.3, 0, dust);
            p.getWorld().spawnParticle(Particle.FLAME, point, 4, 0.2, 0.2, 0.2, 0.02);
            for (Entity t : p.getWorld().getNearbyEntities(point, 1.2, 1.2, 1.2)) {
                if (t != p && isTarget(t) && hit.add((LivingEntity) t)) {
                    strike((LivingEntity) t, 5 + extra, p);
                    t.setFireTicks(80);
                }
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onMobTarget(EntityTargetLivingEntityEvent e) {
        if (e.getTarget() instanceof Player p && p.isSneaking() && equipped(p) == Card.VANISH) e.setCancelled(true);
    }

    // ---------- card damage ----------

    private static final double MIN_DAMAGE = 4; // 2 hearts
    private LivingEntity striking;

    boolean isCardHit(Entity target) {
        return target == striking;
    }

    private void strike(LivingEntity target, double amount, Player source) {
        striking = target;
        target.setNoDamageTicks(0); // a recent hit must not swallow this one
        target.damage(amount, source);
        striking = null;
    }

    // Raises the raw damage until at least 2 hearts get through armour and enchantments
    @SuppressWarnings("deprecation")
    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGHEST)
    public void onCardDamage(EntityDamageByEntityEvent e) {
        if (e.getEntity() != striking) return;
        striking = null;
        // A raised shield still blocks
        if (e.getDamage(EntityDamageEvent.DamageModifier.BLOCKING) < 0) return;
        // Absorption hearts count towards the 2 hearts
        while (e.getFinalDamage() - e.getDamage(EntityDamageEvent.DamageModifier.ABSORPTION) < MIN_DAMAGE
                && e.getDamage() < 100) {
            e.setDamage(e.getDamage() + 0.5);
        }
    }

    private void buff(LivingEntity t, PotionEffectType type, int ticks, int amplifier) {
        t.addPotionEffect(new PotionEffect(type, ticks, amplifier));
    }

    private List<LivingEntity> within(Player p, int radius) {
        return p.getNearbyEntities(radius, radius, radius).stream()
                .filter(this::isTarget).map(t -> (LivingEntity) t).toList();
    }

    // Temporary hollow glass box around a target, for 4 seconds
    private void prison(Location centre) {
        List<Block> placed = new ArrayList<>();
        for (int x = -1; x <= 1; x++) {
            for (int y = -1; y <= 2; y++) {
                for (int z = -1; z <= 1; z++) {
                    if (x == 0 && z == 0 && (y == 0 || y == 1)) continue;
                    Block b = centre.clone().add(x, y, z).getBlock();
                    if (b.getType().isAir()) {
                        b.setType(Material.TINTED_GLASS);
                        placed.add(b);
                        walls.add(b);
                    }
                }
            }
        }
        getServer().getScheduler().runTaskLater(this, () -> placed.forEach(b -> {
            if (walls.remove(b)) b.setType(Material.AIR);
        }), 80L);
    }

    // Drags targets to the spot you are looking at for 4 seconds
    private void blackHole(Player p) {
        Block target = p.getTargetBlockExact(25);
        Location centre = target != null ? target.getLocation().add(0.5, 2, 0.5)
                : p.getEyeLocation().add(p.getLocation().getDirection().multiply(10));
        for (int i = 0; i < 16; i++) {
            getServer().getScheduler().runTaskLater(this, () -> {
                centre.getWorld().spawnParticle(Particle.DUST, centre, 80, 0.8, 0.8, 0.8, 0,
                        new Particle.DustOptions(Vfx.colour(Card.GRAVITY), 1.8f));
                for (Entity t : centre.getWorld().getNearbyEntities(centre, 8, 8, 8)) {
                    if (t == p || !isTarget(t)) continue;
                    Vector in = centre.toVector().subtract(t.getLocation().toVector());
                    if (in.lengthSquared() > 1) t.setVelocity(in.normalize().multiply(0.6));
                }
            }, i * 5L);
        }
    }

    private LivingEntity aimed(Player p) {
        if (p.getTargetEntity(20) instanceof LivingEntity t && isTarget(t)) return t;
        msg(p, "Look at a player or mob within 20 blocks.");
        return null;
    }

    private void platform(Player p) {
        List<Block> placed = new ArrayList<>();
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                Block b = p.getLocation().add(x, -1, z).getBlock();
                if (b.getType().isAir()) {
                    b.setType(Material.TINTED_GLASS);
                    placed.add(b);
                    walls.add(b);
                }
            }
        }
        getServer().getScheduler().runTaskLater(this, () -> placed.forEach(b -> {
            if (walls.remove(b)) b.setType(Material.AIR);
        }), 100L);
    }

    // Own cards plus any card currently borrowed with THIEF
    private List<Card> usable(Player p) {
        List<Card> cards = new ArrayList<>(hand(p));
        Card extra = borrowed.get(p.getUniqueId());
        if (extra != null && !cards.contains(extra)) cards.add(extra);
        return cards;
    }

    private boolean borrow(Player p) {
        List<Player> targets = new ArrayList<>(nearby(p).stream()
                .filter(t -> t instanceof Player).map(t -> (Player) t).toList());
        targets.sort(Comparator.comparingDouble(t -> t.getLocation().distanceSquared(p.getLocation())));
        for (Player target : targets) {
            List<Card> options = new ArrayList<>(hand(target));
            options.removeAll(hand(p));
            options.remove(Card.THIEF);
            if (options.isEmpty()) continue;
            Card card = options.get(random.nextInt(options.size()));
            UUID id = p.getUniqueId();
            int seconds = 30 + 10 * (level(p, Card.THIEF) - 1);
            borrowed.put(id, card);
            // The owner cannot use it while it is borrowed
            cooldowns.merge(target.getUniqueId() + ":" + card, System.currentTimeMillis() + seconds * 1000L, Math::max);
            msg(p, "You borrowed " + card + " for " + seconds + " seconds.");
            msg(target, p.getName() + " borrowed your " + card + " card.");
            getServer().getScheduler().runTaskLater(this, () -> borrowed.remove(id, card), seconds * 20L);
            return true;
        }
        msg(p, "No one within 6 blocks has a card you can borrow.");
        return false;
    }

    // Moves only the user back to where they were about 5 seconds ago
    private boolean rewind(Player p) {
        Deque<Location> trail = history.get(p.getUniqueId());
        if (trail == null || trail.isEmpty() || !trail.peekFirst().getWorld().equals(p.getWorld())) {
            msg(p, "Nowhere to rewind to yet.");
            return false;
        }
        p.leaveVehicle();
        p.setFallDistance(0);
        List<Location> past = new ArrayList<>(trail);
        int seconds = 5 + 2 * (level(p, Card.TIME) - 1);
        p.teleport(past.get(Math.max(0, past.size() - 1 - seconds)));
        trail.clear();
        return true;
    }

    // Lightning without fire: 3 hearts of damage before armour
    private boolean storm(Player p) {
        Block target = p.getTargetBlockExact(30);
        if (target == null) {
            msg(p, "Nothing in range to strike.");
            return false;
        }
        Location at = target.getLocation().add(0.5, 1, 0.5);
        p.getWorld().strikeLightningEffect(at);
        for (Entity t : p.getWorld().getNearbyEntities(at, 3, 3, 3)) {
            if (t instanceof LivingEntity living && !t.equals(p) && isTarget(t)) {
                strike(living, 6 + 2 * (level(p, Card.STORM) - 1), p);
            }
        }
        return true;
    }

    // MIRROR sends the next attack back to the attacker
    @EventHandler(ignoreCancelled = true)
    public void onMirrorHit(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        if (mirrors.getOrDefault(p.getUniqueId(), 0L) < System.currentTimeMillis()) return;
        Entity source = e.getDamager();
        if (source instanceof Projectile shot && shot.getShooter() instanceof Entity shooter) source = shooter;
        if (!(source instanceof LivingEntity attacker) || attacker.equals(p)) return;
        mirrors.remove(p.getUniqueId());
        double damage = e.getDamage();
        e.setCancelled(true);
        getServer().getScheduler().runTask(this, () -> attacker.damage(damage, p));
        p.playSound(p, Sound.ITEM_SHIELD_BLOCK, 1f, 1.4f);
    }

    // A death or disconnect wipes the rewind trail
    @EventHandler
    public void onQuit(PlayerQuitEvent e) { history.remove(e.getPlayer().getUniqueId()); }

    // Pulls every movable entity within 10 blocks towards the player
    private void pull(Player p, int radius) {
        for (Entity t : p.getNearbyEntities(radius, radius, radius)) {
            if (t instanceof ArmorStand || t instanceof Hanging || t instanceof Display
                            || t instanceof AbstractVillager) continue;
            if (t instanceof Player other && other.getGameMode() != GameMode.SURVIVAL) continue;
            Vector in = p.getLocation().toVector().subtract(t.getLocation().toVector());
            double distance = in.length();
            if (distance < 1.5) continue;
            t.setVelocity(in.normalize().multiply(Math.min(1.8, distance * 0.22)).add(new Vector(0, 0.3, 0)));
        }
    }

    // Temporarily turns solid blocks within 5 blocks into nether blocks
    private void netherfy(Player p) {
        List<Block> changed = new ArrayList<>();
        Block centre = p.getLocation().getBlock();
        for (int x = -5; x <= 5; x++) {
            for (int y = -3; y <= 3; y++) {
                for (int z = -5; z <= 5; z++) {
                    if (x * x + y * y + z * z > 30) continue;
                    Block b = centre.getRelative(x, y, z);
                    // Leaves chests, spawners, bedrock and other temporary blocks alone
                    if (!b.getType().isOccluding() || b.getType().getHardness() < 0
                            || b.getState() instanceof TileState
                            || walls.contains(b) || nether.containsKey(b)) continue;
                    nether.put(b, b.getBlockData());
                    int roll = random.nextInt(10);
                    b.setType(roll == 0 ? Material.MAGMA_BLOCK
                            : roll < 3 ? Material.SOUL_SOIL : Material.NETHERRACK, false);
                    changed.add(b);
                }
            }
        }
        getServer().getScheduler().runTaskLater(this, () -> changed.forEach(b -> {
            BlockData old = nether.remove(b);
            if (old != null) b.setBlockData(old, false);
        }), 400L);
    }

    // ---------- reroller ----------

    private ItemStack reroller() {
        ItemStack item = new ItemStack(Material.POPPED_CHORUS_FRUIT);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("Soul Reroller", NamedTextColor.GOLD));
        meta.lore(List.of(Component.text("Right-click to reroll your cards")));
        meta.getPersistentDataContainer().set(rerollKey, PersistentDataType.BYTE, (byte) 1);
        meta.setEnchantmentGlintOverride(true);
        item.setItemMeta(meta);
        return item;
    }

    private boolean isReroller(ItemStack item) {
        return item != null && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(rerollKey);
    }

    // Keeps the same number of cards. A blank player gets one back.
    private void reroll(Player p, ItemStack item) {
        List<Card> h = hand(p);
        int count = Math.max(1, h.size());
        if (count >= Card.values().length) {
            msg(p, "You already hold every card.");
            return;
        }
        List<Card> old = new ArrayList<>(h);
        List<Card> all = new ArrayList<>(List.of(Card.values()));
        do {
            Collections.shuffle(all);
        } while (new HashSet<>(all.subList(0, count)).equals(new HashSet<>(old)));
        h.clear();
        h.addAll(all.subList(0, count));
        item.setAmount(item.getAmount() - 1);
        save();
        p.playSound(p, Sound.ITEM_TOTEM_USE, 0.6f, 1.4f);
        List<Integer> every = new ArrayList<>();
        for (int i = 0; i < h.size(); i++) every.add(i);
        spin(p, new ArrayList<>(h), every, "Your new cards: " + h);
    }

    // ---------- restorer and upgrader ----------

    private ItemStack special(Material type, String name, String lore, NamespacedKey key) {
        ItemStack item = new ItemStack(type);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(name, NamedTextColor.GOLD));
        meta.lore(List.of(Component.text(lore)));
        meta.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        meta.setEnchantmentGlintOverride(true);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack restorer() {
        return special(Material.HEART_OF_THE_SEA, "Soul Restorer",
                "Right-click to win back a card slot", new NamespacedKey(this, "restorer"));
    }

    ItemStack upgrader() {
        return special(Material.DISC_FRAGMENT_5, "Card Upgrader",
                "Use at an altar to upgrade your equipped card", new NamespacedKey(this, "upgrader"));
    }

    ItemStack slotExpander() {
        return special(Material.NETHERITE_UPGRADE_SMITHING_TEMPLATE, "Card Slot Expander",
                "Use at an Expansion Altar to survive and gain a card slot", expanderKey);
    }

    void expandCardSlots(Player p) {
        List<Card> h = hand(p);
        if (h.size() >= 5) return;
        List<Card> options = new ArrayList<>(List.of(Card.values()));
        options.removeAll(h);
        if (options.isEmpty()) return;
        h.add(options.get(random.nextInt(options.size())));
        levels.set(p.getUniqueId() + ".SLOT_EXPANSIONS", expansionCount(p) + 1);
        save();
        p.playSound(p, Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1.1f);
        msg(p, "Your card slots expanded to " + h.size() + ". New card: " + h.get(h.size() - 1));
    }

    int cardCount(Player p) { return hand(p).size(); }

    int expansionCount(Player p) { return levels.getInt(p.getUniqueId() + ".SLOT_EXPANSIONS", 0); }

    void rulesEndProtection(Player p) { rules.endProtectionIfNearPlayers(p); }

    private boolean has(ItemStack item, NamespacedKey key) {
        return item != null && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(key);
    }

    private void restore(Player p, ItemStack item) {
        List<Card> h = hand(p);
        if (h.size() > 2) {
            msg(p, "This only works when you have 2 or fewer card slots.");
            return;
        }
        List<Card> options = new ArrayList<>(List.of(Card.values()));
        options.removeAll(h);
        Card gained = brokenFirst(p, options);
        h.add(gained);
        item.setAmount(item.getAmount() - 1);
        save();
        p.playSound(p, Sound.ITEM_TOTEM_USE, 0.6f, 1.2f);
        msg(p, "You won back a card slot: " + gained);
    }

    private void upgradeCard(Player p, ItemStack item) {
        List<Card> h = hand(p);
        if (h.isEmpty()) {
            msg(p, "You have no card to upgrade.");
            return;
        }
        List<Card> shown = usable(p);
        Card card = shown.get(selected.getOrDefault(p.getUniqueId(), 0) % shown.size());
        if (isCracked(p, card)) {
            msg(p, "Repair that card before upgrading it.");
            return;
        }
        if (!h.contains(card) || level(p, card) >= MAX_LEVEL) {
            msg(p, "Equip one of your own cards that is below level 4.");
            return;
        }
        if (!altars.start(p, card, level(p, card) + 1)) return;
        rules.endProtectionIfNearPlayers(p);
        item.setAmount(item.getAmount() - 1);
    }

    // ---------- cracked cards ----------

    // Cracks the equipped card, or a random one if a borrowed card is equipped
    private void crack(Player p) {
        List<Card> h = hand(p);
        List<Card> shown = usable(p);
        Card equipped = shown.get(selected.getOrDefault(p.getUniqueId(), 0) % shown.size());
        Card card = h.contains(equipped) ? equipped : h.get(random.nextInt(h.size()));
        levels.set(p.getUniqueId() + ".CRACKED_" + card, true);
        msg(p, "Your " + card + " card cracked. Repair it before your next death or it breaks.");
    }

    private Card brokenFirst(Player p, List<Card> options) {
        return options.stream().filter(c -> isCracked(p, c)).findFirst()
                .orElseGet(() -> options.get(random.nextInt(options.size())));
    }

    private ItemStack repairer() {
        return special(Material.RESIN_BRICK, "Card Repairer",
                "Right-click to repair a cracked card", new NamespacedKey(this, "repairer"));
    }

    private void repairCard(Player p, ItemStack item) {
        List<Card> broken = new ArrayList<>(hand(p));
        broken.removeIf(c -> !isCracked(p, c));
        if (broken.isEmpty()) {
            msg(p, "You hold no cracked card. Restore a broken card first.");
            return;
        }
        List<Card> shown = usable(p);
        Card equipped = shown.get(selected.getOrDefault(p.getUniqueId(), 0) % shown.size());
        Card card = broken.contains(equipped) ? equipped : broken.get(0);
        levels.set(p.getUniqueId() + ".CRACKED_" + card, null);
        item.setAmount(item.getAmount() - 1);
        save();
        p.playSound(p, Sound.BLOCK_ANVIL_USE, 1f, 1.2f);
        msg(p, card + " repaired. It is level " + level(p, card) + " again.");
    }

    private ItemStack singleReroller() {
        return special(Material.PRISMARINE_CRYSTALS, "Card Swapper",
                "Right-click and choose one card to reroll", new NamespacedKey(this, "single_reroller"));
    }

    private void rerollOne(Player p, Card old) {
        ItemStack item = p.getInventory().getItemInMainHand();
        List<Card> h = hand(p);
        if (!has(item, swapKey) || !h.contains(old)) {
            msg(p, "Hold the Card Swapper and pick one of your own cards.");
            return;
        }
        List<Card> options = new ArrayList<>(List.of(Card.values()));
        options.removeAll(h);
        if (options.isEmpty()) {
            msg(p, "You already hold every card.");
            return;
        }
        Card gained = options.get(random.nextInt(options.size()));
        h.set(h.indexOf(old), gained);
        item.setAmount(item.getAmount() - 1);
        save();
        p.playSound(p, Sound.ITEM_TOTEM_USE, 0.6f, 1.6f);
        spin(p, new ArrayList<>(h), List.of(h.indexOf(gained)), "Swapped " + old + " for " + gained + ".");
    }

    // Stops the deck and reroller being used up in normal recipes
    @EventHandler
    public void onCraft(PrepareItemCraftEvent e) {
        for (ItemStack item : e.getInventory().getMatrix()) {
            if (isDeck(item) || isReroller(item) || has(item, restoreKey) || has(item, upgradeKey)
                    || has(item, swapKey) || has(item, repairKey) || has(item, expanderKey)) {
                e.getInventory().setResult(null);
            }
        }
    }

    // Mobs and survival players, never villagers or armour stands
    private boolean isTarget(Entity t) {
        if (!(t instanceof LivingEntity) || t instanceof ArmorStand || t instanceof AbstractVillager) return false;
        return !(t instanceof Player other)
                || (other.getGameMode() == GameMode.SURVIVAL && !rules.isProtected(other));
    }

    private List<LivingEntity> nearby(Player p) {
        return p.getNearbyEntities(6, 6, 6).stream()
                .filter(t -> isTarget(t) && t.getLocation().distanceSquared(p.getLocation()) <= 36)
                .map(t -> (LivingEntity) t)
                .toList();
    }

    // Wall blocks must never drop items
    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (walls.contains(e.getBlock()) || nether.containsKey(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockBoom(BlockExplodeEvent e) {
        e.blockList().removeIf(b -> walls.contains(b) || nether.containsKey(b));
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntityBoom(EntityExplodeEvent e) {
        e.blockList().removeIf(b -> walls.contains(b) || nether.containsKey(b));
    }

    @EventHandler(ignoreCancelled = true)
    public void onPush(BlockPistonExtendEvent e) {
        if (e.getBlocks().stream().anyMatch(b -> walls.contains(b) || nether.containsKey(b))) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPull(BlockPistonRetractEvent e) {
        if (e.getBlocks().stream().anyMatch(b -> walls.contains(b) || nether.containsKey(b))) e.setCancelled(true);
    }

    // ---------- stealing ----------

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        e.getDrops().removeIf(this::isDeck);
        Player victim = e.getPlayer();
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta skull = (SkullMeta) head.getItemMeta();
        skull.setOwningPlayer(victim);
        head.setItemMeta(skull);
        e.getDrops().add(head);
        history.remove(victim.getUniqueId());
        mirrors.remove(victim.getUniqueId());
        borrowed.remove(victim.getUniqueId());
        Player killer = victim.getKiller() != null ? victim.getKiller() : rules.lastAttacker(victim);

        // Reward first, so the killer's card is chosen before anything changes
        if (killer != null && !killer.equals(victim)) reward(killer, victim);

        // Every death costs one card slot, along with that card's upgrades
        List<Card> h = hand(victim);
        // One death cracks a card, the next breaks it. A last card is always safe.
        if (h.size() > 1) {
            Card broken = h.stream().filter(c -> isCracked(victim, c)).findFirst().orElse(null);
            if (broken != null) {
                h.remove(broken);
                msg(victim, "Your cracked " + broken + " card broke. Restore it, then repair it.");
            } else {
                crack(victim);
            }
        }
        save();
    }

    // A kill refills a lost slot, or upgrades the equipped card
    private void reward(Player killer, Player victim) {
        String pair = killer.getUniqueId() + ":" + victim.getUniqueId();
        long now = System.currentTimeMillis();
        if (steals.getOrDefault(pair, 0L) > now) return;
        steals.put(pair, now + getConfig().getLong("steal-cooldown-minutes") * 60000);

        List<Card> mine = hand(killer);
        if (mine.size() < 3) {
            List<Card> options = new ArrayList<>(List.of(Card.values()));
            options.removeAll(mine);
            Card gained = brokenFirst(killer, options);
            mine.add(gained);
            msg(killer, "You won back a card slot: " + gained);
        } else {
            killer.getInventory().addItem(upgrader()).values()
                    .forEach(rest -> killer.getWorld().dropItem(killer.getLocation(), rest));
            msg(killer, "You earned a Card Upgrader. Use it at an altar.");
        }
        killer.playSound(killer, Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);
        save();
    }

    void setLevel(Player p, Card card, int level) {
        levels.set(p.getUniqueId() + "." + card, level);
        save();
    }

    private boolean isCracked(Player p, Card card) {
        return levels.getBoolean(p.getUniqueId() + ".CRACKED_" + card);
    }

    private int level(Player p, Card card) {
        if (isCracked(p, card)) return 1;
        return levels.getInt(p.getUniqueId() + "." + card, 1);
    }

    // Level 1 = full cooldown, level 2 = 80%, level 3 = 60%
    private long cooldownMillis(Player p, Card card, String path) {
        return getConfig().getLong(path) * (1200 - 200L * level(p, card));
    }

    // ---------- commands ----------

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 2 && args[0].equalsIgnoreCase("altar")) {
            if (!(sender instanceof Player admin) || !sender.hasPermission("soulcards.admin")) return false;
            altars.command(admin, args[1]);
            return true;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("resetlimit")) {
            if (!sender.hasPermission("soulcards.admin")) return false;
            sender.sendMessage(rules.resetLimit(args[1]) ? "Limit reset." : "That item has no limit.");
            return true;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("reset")) {
            if (!sender.hasPermission("soulcards.admin")) return false;
            Player target = getServer().getPlayerExact(args[1]);
            if (target == null) return false;
            hands.remove(target.getUniqueId());
            levels.set(target.getUniqueId().toString(), null);
            setup(target);
            msg(target, "Your cards were reset: " + hand(target));
            return true;
        }
        if (!(sender instanceof Player p)) return false;
        if (args.length == 1 && args[0].equalsIgnoreCase("menu")) {
            openMenu(p, false);
            return true;
        }
        if (args.length == 0) {
            msg(p, "Your cards: " + (hand(p).isEmpty() ? "none (blank)" : hand(p).toString()));
            return true;
        }
        if (args.length != 3 || !args[0].equalsIgnoreCase("give")) return false;

        Player target = getServer().getPlayerExact(args[1]);
        if (target == null || target.equals(p) || !target.getWorld().equals(p.getWorld())
                || target.getLocation().distanceSquared(p.getLocation()) > 100) {
            msg(p, "That player must be within 10 blocks.");
            return true;
        }
        Card card;
        try {
            card = Card.valueOf(args[2].toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            msg(p, "Unknown card.");
            return true;
        }
        if (hand(p).size() <= 1) {
            msg(p, "You can't give away your last card.");
            return true;
        }
        if (isCracked(p, card)) {
            msg(p, "Repair that card before giving it away.");
            return true;
        }
        if (!hand(p).contains(card) || hand(target).contains(card)) {
            msg(p, "You don't have that card, or they already do.");
            return true;
        }
        hand(p).remove(card);
        hand(target).add(card);
        save();
        msg(p, "You gave " + card + " to " + target.getName() + ".");
        msg(target, p.getName() + " gave you " + card + ".");
        return true;
    }
}
