package soulcards;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

// Coloured, shaped particle effects for the cards
final class Vfx {

    private Vfx() { }

    private static boolean isNewCard(SoulCards.Card card) {
        return switch (card) {
            case BLOOD, TIDE, NATURE, ECHO, TITAN, HUNTER -> true;
            default -> false;
        };
    }

    static Color colour(SoulCards.Card card) {
        return switch (card) {
            case DASH -> Color.fromRGB(235, 245, 255);
            case GRAPPLE -> Color.fromRGB(150, 100, 60);
            case WALL -> Color.fromRGB(120, 90, 160);
            case FROST -> Color.fromRGB(110, 210, 255);
            case PULSE -> Color.fromRGB(40, 220, 190);
            case VANISH -> Color.fromRGB(70, 70, 80);
            case STRENGTH -> Color.fromRGB(220, 30, 40);
            case INFERNO -> Color.fromRGB(255, 120, 20);
            case GRAVITY -> Color.fromRGB(150, 40, 230);
            case MIRROR -> Color.fromRGB(200, 230, 235);
            case THIEF -> Color.fromRGB(60, 160, 70);
            case TIME -> Color.fromRGB(245, 200, 60);
            case STORM -> Color.fromRGB(255, 250, 120);
            case SPEED -> Color.fromRGB(170, 255, 0);
            case BLOOD -> Color.fromRGB(150, 12, 35);
            case TIDE -> Color.fromRGB(20, 85, 180);
            case NATURE -> Color.fromRGB(75, 170, 55);
            case ECHO -> Color.fromRGB(150, 235, 240);
            case TITAN -> Color.fromRGB(170, 110, 55);
            case HUNTER -> Color.fromRGB(225, 155, 35);
        };
    }

    private static void dot(Location at, Color colour) {
        at.getWorld().spawnParticle(Particle.DUST, at, 1, 0, 0, 0, 0,
                new Particle.DustOptions(colour, 1.2f));
    }

    // Runs a drawing step every other tick, a set number of times
    private static void animate(SoulCards plugin, Player p, int steps, IntConsumer draw) {
        int[] step = {0};
        plugin.getServer().getScheduler().runTaskTimer(plugin, task -> {
            if (step[0] >= steps || !p.isOnline() || p.isDead()) {
                task.cancel();
                return;
            }
            draw.accept(step[0]++);
        }, 0L, 2L);
    }

    private static void ring(Location centre, double radius, Color colour) {
        for (int degrees = 0; degrees < 360; degrees += 12) {
            double angle = Math.toRadians(degrees);
            dot(centre.clone().add(Math.cos(angle) * radius, 0, Math.sin(angle) * radius), colour);
        }
    }

    // Two strands winding up the player, used by every card
    static void spiral(SoulCards plugin, Player p, SoulCards.Card card) {
        Color colour = colour(card);
        animate(plugin, p, 8, step -> {
            for (int strand = 0; strand < 2; strand++) {
                double angle = step * 0.9 + strand * Math.PI;
                dot(p.getLocation().add(Math.cos(angle), step * 0.28, Math.sin(angle)), colour);
            }
        });
    }

    static void cast(SoulCards plugin, Player p, SoulCards.Card card) {
        if (isNewCard(card)) {
            castNew(plugin, p, card);
            return;
        }
        Color colour = colour(card);
        spiral(plugin, p, card);
        switch (card) {
            case DASH -> animate(plugin, p, 10, step -> p.getWorld().spawnParticle(Particle.DUST,
                    p.getLocation().add(0, 1, 0), 12, 0.25, 0.5, 0.25, 0,
                    new Particle.DustOptions(colour, 1.4f)));
            case GRAPPLE -> {
                Block target = p.getTargetBlockExact(60);
                if (target == null) return;
                Location from = p.getEyeLocation().subtract(0, 0.4, 0);
                Vector line = target.getLocation().add(0.5, 0.5, 0.5).toVector().subtract(from.toVector());
                for (double d = 0; d < line.length(); d += 0.5) {
                    dot(from.clone().add(line.clone().normalize().multiply(d)), colour);
                }
            }
            case GRAVITY -> animate(plugin, p, 10, step ->
                    ring(p.getLocation().add(0, 0.2, 0), Math.max(0.5, 5 - step * 0.5), colour));
            case MIRROR -> animate(plugin, p, 50, step -> {
                for (int side = 0; side < 3; side++) {
                    double angle = step * 0.35 + side * Math.PI * 2 / 3;
                    dot(p.getLocation().add(Math.cos(angle) * 0.9, 1, Math.sin(angle) * 0.9), colour);
                }
            });
            case TIME -> animate(plugin, p, 12, step -> {
                Location centre = p.getLocation().add(0, 0.1, 0);
                ring(centre, 1.8, colour);
                double angle = step * Math.PI / 6;
                for (double r = 0.2; r < 1.6; r += 0.2) {
                    dot(centre.clone().add(Math.cos(angle) * r, 0, Math.sin(angle) * r), colour);
                }
            });
            case STRENGTH, INFERNO, SPEED -> animate(plugin, p, 15, step -> p.getWorld().spawnParticle(
                    Particle.DUST, p.getLocation().add(0, 0.2, 0), 8, 0.4, 0.1, 0.4, 0,
                    new Particle.DustOptions(colour, 1.4f)));
            default -> ring(p.getLocation().add(0, 0.2, 0), 1.5, colour);
        }
    }

    // A widening shockwave for level 4 special moves
    static void special(SoulCards plugin, Player p, SoulCards.Card card) {
        if (isNewCard(card)) {
            specialNew(plugin, p, card);
            return;
        }
        Color colour = colour(card);
        Location centre = p.getLocation().add(0, 0.2, 0);
        spiral(plugin, p, card);
        animate(plugin, p, 8, step -> ring(centre, 1 + step, colour));
    }

    // Lightning when the ritual starts, then orbiting rings until it ends
    static void ritual(SoulCards plugin, Player p, SoulCards.Card card, Location altar,
                       BooleanSupplier running) {
        Color colour = colour(card);
        altar.getWorld().strikeLightningEffect(altar); // visual only, no damage
        int[] step = {0};
        plugin.getServer().getScheduler().runTaskTimer(plugin, task -> {
            if (!running.getAsBoolean() || !p.isOnline() || p.isDead()) {
                task.cancel();
                return;
            }
            int now = step[0]++;
            if (isNewCard(card)) {
                ritualNew(p, card, altar, now);
                return;
            }
            ring(p.getLocation().add(0, 0.1, 0), 1.8, colour);
            // A ring that sweeps up and down the player
            ring(p.getLocation().add(0, 1.1 + Math.sin(now * 0.15), 0), 0.9, colour);
            for (int orb = 0; orb < 3; orb++) {
                double angle = now * 0.25 + orb * Math.PI * 2 / 3;
                p.getWorld().spawnParticle(Particle.DUST,
                        p.getLocation().add(Math.cos(angle) * 1.8, 1.2, Math.sin(angle) * 1.8),
                        1, 0, 0, 0, 0, new Particle.DustOptions(colour, 2f));
            }
            if (now % 10 == 0) {
                p.getWorld().playSound(p.getLocation(), Sound.BLOCK_BEACON_AMBIENT, 1.5f, 1.4f);
            }
        }, 0L, 2L);
    }

    // Finale: the card rises and spins inside a helix, then explodes into shockwaves
    static void upgraded(SoulCards plugin, Player p, SoulCards.Card card, Material icon) {
        if (isNewCard(card)) {
            upgradedNew(plugin, p, card, icon);
            return;
        }
        Color colour = colour(card);
        ItemDisplay floating = p.getWorld().spawn(above(p, 1), ItemDisplay.class, d -> {
            d.setItemStack(new ItemStack(icon));
            d.setBillboard(Display.Billboard.FIXED);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setGlowing(true);
            d.setGlowColorOverride(colour);
            d.setTeleportDuration(2);
            d.setPersistent(false);
        });
        int[] step = {0};
        plugin.getServer().getScheduler().runTaskTimer(plugin, task -> {
            int now = step[0]++;
            if (now >= 45 || !p.isOnline() || p.isDead()) {
                floating.remove();
                task.cancel();
                return;
            }
            if (now < 30) { // charge up
                Location spot = above(p, 1 + now * 0.07);
                spot.setYaw(now * 36f);
                floating.teleport(spot);
                for (int strand = 0; strand < 3; strand++) {
                    double angle = now * 0.5 + strand * Math.PI * 2 / 3;
                    double radius = 2 - now * 0.05;
                    dot(p.getLocation().add(Math.cos(angle) * radius, now * 0.12,
                            Math.sin(angle) * radius), colour);
                }
                p.getWorld().playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME,
                        1f, 0.5f + now * 0.05f);
                return;
            }
            if (now == 30) { // blast
                floating.remove();
                p.getWorld().strikeLightningEffect(p.getLocation());
                p.getWorld().spawnParticle(Particle.EXPLOSION_EMITTER, above(p, 2), 1);
                p.getWorld().spawnParticle(Particle.DUST, above(p, 1.5),
                        250, 1.5, 1.5, 1.5, 0, new Particle.DustOptions(colour, 2f));
                p.getWorld().playSound(p.getLocation(), Sound.ITEM_TOTEM_USE, 1.5f, 1f);
            }
            double radius = 1 + (now - 30) * 0.6;
            ring(p.getLocation().add(0, 0.2, 0), radius, colour);
            ring(p.getLocation().add(0, 1.2, 0), radius * 0.7, colour);
        }, 0L, 2L);
    }

    private static Location above(Player p, double height) {
        Location at = p.getLocation().add(0, height, 0);
        at.setYaw(0);
        at.setPitch(0);
        return at;
    }

    private static void castNew(SoulCards plugin, Player p, SoulCards.Card card) {
        Color colour = colour(card);
        animate(plugin, p, 14, step -> {
            Location at = p.getLocation();
            double angle = step * 0.48;
            switch (card) {
                case BLOOD -> {
                    for (int drop = 0; drop < 5; drop++) {
                        double a = angle + drop * Math.PI * 2 / 5;
                        dot(at.clone().add(Math.cos(a) * 0.8, 0.2 + (step % 5) * 0.18,
                                Math.sin(a) * 0.8), colour);
                    }
                    p.getWorld().spawnParticle(Particle.DAMAGE_INDICATOR, at.add(0, 1, 0), 3,
                            0.3, 0.4, 0.3, 0);
                }
                case TIDE -> {
                    double radius = 0.6 + step * 0.06;
                    for (int i = 0; i < 3; i++) {
                        double a = angle + i * Math.PI * 2 / 3;
                        Location drop = at.clone().add(Math.cos(a) * radius, 0.35 + step * 0.08,
                                Math.sin(a) * radius);
                        p.getWorld().spawnParticle(Particle.BUBBLE, drop, 2, 0, 0, 0, 0.02);
                        p.getWorld().spawnParticle(Particle.SPLASH, drop, 1, 0, 0, 0, 0);
                    }
                }
                case NATURE -> {
                    for (int root = 0; root < 6; root++) {
                        double a = root * Math.PI / 3;
                        double radius = 0.4 + step * 0.09;
                        p.getWorld().spawnParticle(Particle.COMPOSTER,
                                at.clone().add(Math.cos(a) * radius, 0.1 + (step % 4) * 0.12,
                                        Math.sin(a) * radius), 1, 0, 0, 0, 0);
                    }
                    dot(at.add(0, 1.8, 0), colour);
                }
                case ECHO -> {
                    for (int ring = 0; ring < 3; ring++) {
                        double radius = 0.45 + ring * 0.42 + Math.sin(angle) * 0.08;
                        ring(at.clone().add(0, 0.3 + ring * 0.55, 0), radius, colour);
                    }
                    p.getWorld().spawnParticle(Particle.NOTE, at.add(0, 2, 0), 2, 0.3, 0.2, 0.3, 0);
                }
                case TITAN -> {
                    double radius = 0.6 + step * 0.12;
                    ring(at.clone().add(0, 0.08, 0), radius, colour);
                    p.getWorld().spawnParticle(Particle.BLOCK, at.add(0, 0.1, 0), 5,
                            0.8, 0.1, 0.8, 0.12, Material.COBBLESTONE.createBlockData());
                }
                case HUNTER -> {
                    for (int arrow = 0; arrow < 4; arrow++) {
                        double a = angle + arrow * Math.PI / 2;
                        Location trail = at.clone().add(Math.cos(a) * 1.1, 1 + arrow * 0.22,
                                Math.sin(a) * 1.1);
                        p.getWorld().spawnParticle(Particle.CRIT, trail, 2, 0.04, 0.04, 0.04, 0);
                        dot(trail, colour);
                    }
                }
                default -> { }
            }
        });
    }

    private static void specialNew(SoulCards plugin, Player p, SoulCards.Card card) {
        Color colour = colour(card);
        animate(plugin, p, 24, step -> {
            Location centre = p.getLocation().add(0, 0.15, 0);
            double phase = step * 0.42;
            switch (card) {
                case BLOOD -> {
                    double radius = 5.5 - step * 0.16;
                    ring(centre, Math.max(0.4, radius), colour);
                    for (int n = 0; n < 8; n++) {
                        double a = n * Math.PI / 4 + phase;
                        dot(centre.clone().add(Math.cos(a) * radius, 0.7 + Math.sin(phase) * 0.2,
                                Math.sin(a) * radius), colour);
                    }
                }
                case TIDE -> {
                    for (int height = 0; height < 5; height++) {
                        double radius = Math.max(0.25, 3.2 - height * 0.45 - step * 0.07);
                        double a = phase + height * 0.9;
                        Location point = centre.clone().add(Math.cos(a) * radius, height * 0.42,
                                Math.sin(a) * radius);
                        p.getWorld().spawnParticle(Particle.BUBBLE, point, 5, 0.12, 0.08, 0.12, 0.02);
                        dot(point, colour);
                    }
                }
                case NATURE -> {
                    double radius = 1.3 + step * 0.17;
                    ring(centre, radius, colour);
                    for (int root = 0; root < 8; root++) {
                        double a = root * Math.PI / 4 + phase * 0.2;
                        p.getWorld().spawnParticle(Particle.COMPOSTER,
                                centre.clone().add(Math.cos(a) * radius, 0.15 + (step % 5) * 0.12,
                                        Math.sin(a) * radius), 2, 0, 0, 0, 0);
                    }
                }
                case ECHO -> {
                    for (int pulse = 0; pulse < 4; pulse++) {
                        double radius = 0.6 + ((step * 0.25 + pulse * 1.25) % 4.4);
                        ring(centre.clone().add(0, pulse * 0.38, 0), radius, colour);
                    }
                    p.getWorld().spawnParticle(Particle.SONIC_BOOM, centre.clone().add(0, 1, 0), 1);
                }
                case TITAN -> {
                    ring(centre, 1 + step * 0.2, colour);
                    if (step % 3 == 0) {
                        p.getWorld().spawnParticle(Particle.BLOCK, centre, 20, 2.8, 0.2, 2.8, 0.25,
                                Material.COBBLESTONE.createBlockData());
                    }
                }
                case HUNTER -> {
                    for (int shaft = 0; shaft < 5; shaft++) {
                        double a = shaft * Math.PI * 2 / 5 + phase;
                        Location from = centre.clone().add(Math.cos(a) * 5, 6, Math.sin(a) * 5);
                        Location to = centre.clone().add(Math.cos(a) * 2, 0, Math.sin(a) * 2);
                        Vector line = to.toVector().subtract(from.toVector());
                        for (double d = 0; d < line.length(); d += 0.7) {
                            Location point = from.clone().add(line.clone().normalize().multiply(d));
                            p.getWorld().spawnParticle(Particle.CRIT, point, 1, 0, 0, 0, 0);
                            if (d % 1.35 < 0.45) dot(point, colour);
                        }
                    }
                }
                default -> { }
            }
        });
    }

    private static void ritualNew(Player p, SoulCards.Card card, Location altar, int now) {
        Color colour = colour(card);
        altar.getWorld().spawnParticle(Particle.DUST, altar.clone().add(0, 1.2, 0), 8,
                0.5, 0.7, 0.5, 0, new Particle.DustOptions(colour, 1.8f));
        Location at = p.getLocation();
        double spin = now * 0.22;
        switch (card) {
            case BLOOD -> {
                ring(at.clone().add(0, 0.2, 0), 1.5, colour);
                for (int i = 0; i < 4; i++) dot(at.clone().add(Math.cos(spin + i * Math.PI / 2),
                        0.4 + i * 0.45, Math.sin(spin + i * Math.PI / 2)), colour);
            }
            case TIDE -> {
                for (int i = 0; i < 3; i++) {
                    double a = spin + i * Math.PI * 2 / 3;
                    Location drop = at.clone().add(Math.cos(a) * 1.7, 0.7 + i * 0.35, Math.sin(a) * 1.7);
                    p.getWorld().spawnParticle(Particle.BUBBLE, drop, 4, 0.1, 0.1, 0.1, 0.02);
                    dot(drop, colour);
                }
            }
            case NATURE -> {
                ring(at.clone().add(0, 0.1, 0), 2.1, colour);
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4 + spin;
                    p.getWorld().spawnParticle(Particle.COMPOSTER,
                            at.clone().add(Math.cos(a) * 2, 0.2, Math.sin(a) * 2), 2, 0.1, 0.1, 0.1, 0);
                }
            }
            case ECHO -> {
                ring(at.clone().add(0, 0.5, 0), 1.1, colour);
                ring(at.clone().add(0, 1.5, 0), 2.1, colour);
                if (now % 30 == 0) p.getWorld().playSound(at, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.6f, 1.6f);
            }
            case TITAN -> {
                ring(at.clone().add(0, 0.12, 0), 2.5, colour);
                p.getWorld().spawnParticle(Particle.BLOCK, at, 10, 0.8, 0.15, 0.8, 0.1,
                        Material.COBBLESTONE.createBlockData());
            }
            case HUNTER -> {
                for (int i = 0; i < 4; i++) {
                    double a = spin + i * Math.PI / 2;
                    Location point = at.clone().add(Math.cos(a) * 2.2, 1 + (i % 2), Math.sin(a) * 2.2);
                    p.getWorld().spawnParticle(Particle.CRIT, point, 2, 0, 0, 0, 0);
                    dot(point, colour);
                }
            }
            default -> { }
        }
    }

    private static void upgradedNew(SoulCards plugin, Player p, SoulCards.Card card, Material icon) {
        Color colour = colour(card);
        ItemDisplay floating = p.getWorld().spawn(above(p, 1), ItemDisplay.class, d -> {
            d.setItemStack(new ItemStack(icon));
            d.setBillboard(Display.Billboard.FIXED);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setGlowing(true);
            d.setGlowColorOverride(colour);
            d.setPersistent(false);
        });
        animate(plugin, p, 36, step -> {
            Location at = above(p, 1.2 + Math.sin(step * 0.2) * 0.25);
            at.setYaw(step * 18f);
            floating.teleport(at);
            double radius = 0.65 + step * 0.035;
            switch (card) {
                case BLOOD -> {
                    ring(p.getLocation().add(0, 0.2, 0), radius + 1, colour);
                    for (int i = 0; i < 6; i++) dot(p.getLocation().add(Math.cos(step * 0.3 + i) * radius,
                            0.3 + i * 0.35, Math.sin(step * 0.3 + i) * radius), colour);
                }
                case TIDE -> {
                    for (int i = 0; i < 4; i++) {
                        double a = step * 0.3 + i * Math.PI / 2;
                        Location drop = p.getLocation().add(Math.cos(a) * radius, 0.4 + i * 0.4,
                                Math.sin(a) * radius);
                        p.getWorld().spawnParticle(Particle.BUBBLE, drop, 3, 0.1, 0.1, 0.1, 0.02);
                        dot(drop, colour);
                    }
                }
                case NATURE -> {
                    ring(p.getLocation().add(0, 0.1, 0), radius + 0.8, colour);
                    p.getWorld().spawnParticle(Particle.COMPOSTER, p.getLocation().add(0, 1, 0), 8,
                            radius, 0.8, radius, 0);
                }
                case ECHO -> {
                    ring(p.getLocation().add(0, 0.4, 0), radius, colour);
                    ring(p.getLocation().add(0, 1.4, 0), radius + 0.65, colour);
                    if (step % 8 == 0) p.getWorld().spawnParticle(Particle.NOTE,
                            p.getLocation().add(0, 2, 0), 3, 0.4, 0.2, 0.4, 0);
                }
                case TITAN -> {
                    ring(p.getLocation().add(0, 0.08, 0), radius + 1.2, colour);
                    p.getWorld().spawnParticle(Particle.BLOCK, p.getLocation(), 12,
                            radius, 0.1, radius, 0.1, Material.COBBLESTONE.createBlockData());
                }
                case HUNTER -> {
                    for (int i = 0; i < 8; i++) {
                        double a = step * 0.35 + i * Math.PI / 4;
                        Location point = p.getLocation().add(Math.cos(a) * radius, 0.6 + i * 0.2,
                                Math.sin(a) * radius);
                        p.getWorld().spawnParticle(Particle.CRIT, point, 2, 0, 0, 0, 0);
                        dot(point, colour);
                    }
                }
                default -> { }
            }
            if (step == 30) {
                p.getWorld().spawnParticle(Particle.EXPLOSION_EMITTER, above(p, 1.5), 1);
                p.getWorld().playSound(p.getLocation(), Sound.ITEM_TOTEM_USE, 1f, 1.2f);
                floating.remove();
            }
        });
        plugin.getServer().getScheduler().runTaskLater(plugin, floating::remove, 72L);
    }

    // Tall beam, visible from far away, over someone performing a ritual
    static void beam(Player p, SoulCards.Card card) {
        Particle.DustOptions dust = new Particle.DustOptions(colour(card), 3f);
        for (int height = 3; height <= 40; height++) {
            p.getWorld().spawnParticle(Particle.DUST, p.getLocation().add(0, height, 0),
                    2, 0.1, 0.3, 0.1, 0, dust, true);
        }
    }
}
