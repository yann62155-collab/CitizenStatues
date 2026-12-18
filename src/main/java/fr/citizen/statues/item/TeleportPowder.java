package fr.citizen.statues.item;

import fr.citizen.statues.CitizenStatues;
import fr.citizen.statues.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Règle d'utilisation des statues : le joueur doit porter de la poudre de téléportation dans son inventaire.
 * Réglages dans config/citizenstatues-poudre.properties :
 * obligatoire=true|false, quantite=nombre de pincées consommées par voyage (0 = il suffit d'en avoir sur soi).
 */
public final class TeleportPowder {
    private static final String FILE = "citizenstatues-poudre.properties";
    private static volatile boolean required = true;
    private static volatile int amount = 1;
    private static volatile boolean loaded;

    private TeleportPowder() {}

    public static synchronized void reload() {
        Path file = FMLPaths.CONFIGDIR.get().resolve(FILE);
        Properties props = new Properties();
        try {
            if (Files.exists(file)) {
                try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) { props.load(in); }
            }
            required = Boolean.parseBoolean(props.getProperty("obligatoire", "true").trim());
            amount = Math.max(0, Math.min(64, Integer.parseInt(props.getProperty("quantite", "1").trim())));
            if (!Files.exists(file)) {
                props.setProperty("obligatoire", String.valueOf(required));
                props.setProperty("quantite", String.valueOf(amount));
                Files.createDirectories(file.getParent());
                try (Writer out = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                    props.store(out, "Poudre de teleportation des statues guides : obligatoire=true/false, "
                            + "quantite=pincees consommees par voyage (0 = il suffit d'en avoir sur soi)");
                }
            }
        } catch (IOException | NumberFormatException ex) {
            CitizenStatues.LOGGER.warn("Reglages de la poudre de teleportation illisibles, valeurs par defaut utilisees : {}",
                    ex.getMessage());
            required = true;
            amount = 1;
        }
        loaded = true;
    }

    private static void ensureLoaded() {
        if (!loaded) reload();
    }

    public static boolean required() {
        ensureLoaded();
        return required;
    }

    public static int amountPerTrip() {
        ensureLoaded();
        return amount;
    }

    /** Les joueurs en créatif (administration) ne sont pas concernés. */
    private static boolean exempt(ServerPlayer player) {
        return player.getAbilities().instabuild;
    }

    public static int count(ServerPlayer player) {
        int total = 0;
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.is(ModItems.TELEPORT_POWDER.get())) total += stack.getCount();
        }
        return total;
    }

    /** Vrai si le joueur peut voyager avec une statue maintenant. */
    public static boolean hasEnough(ServerPlayer player) {
        if (!required() || exempt(player)) return true;
        return count(player) >= Math.max(1, amountPerTrip());
    }

    /** Retire la poudre après un voyage réussi. */
    public static void consume(ServerPlayer player) {
        if (!required() || exempt(player)) return;
        int remaining = amountPerTrip();
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize() && remaining > 0; i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.is(ModItems.TELEPORT_POWDER.get())) continue;
            int taken = Math.min(remaining, stack.getCount());
            stack.shrink(taken);
            remaining -= taken;
        }
        inventory.setChanged();
    }

    public static Component missingMessage() {
        int needed = Math.max(1, amountPerTrip());
        String quantity = needed == 1 ? "de la poudre de téléportation" : needed + " pincées de poudre de téléportation";
        return Component.literal("Il te faut " + quantity + " dans ton inventaire pour voyager avec ce guide. "
                + "Les potionnistes du royaume en préparent.").withStyle(ChatFormatting.LIGHT_PURPLE);
    }
}
