package fr.citizen.statues.registry;

import fr.citizen.statues.CitizenStatues;
import fr.citizen.statues.data.StatueDataService;
import fr.citizen.statues.entity.GuideStatueEntity;
import fr.citizen.statues.network.PlayerDestinationsPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Détection des joueurs devant une statue guide.
 *
 * <ul>
 *   <li>Le guide s'active quand le joueur arrive à {@value #TRIGGER_DISTANCE} bloc de la statue.</li>
 *   <li>Il ne se réactive pas tant que le joueur reste devant : il doit s'éloigner d'au moins
 *       {@value #RELEASE_DISTANCE} blocs puis revenir.</li>
 *   <li>Après une téléportation (ainsi qu'à la connexion et à la réapparition), le joueur doit d'abord
 *       s'écarter de {@value #ARRIVAL_CLEARANCE} blocs de son point d'arrivée : arriver à côté d'une statue
 *       ne la déclenche pas.</li>
 * </ul>
 */
@EventBusSubscriber(modid = CitizenStatues.MOD_ID, bus = EventBusSubscriber.Bus.GAME)
public final class StatueProximityEvents {
    /** Distance (en blocs) entre le joueur et la statue pour déclencher le guide. */
    public static final double TRIGGER_DISTANCE = 1.0D;
    /** Distance à dépasser pour que la statue puisse de nouveau détecter le joueur. */
    public static final double RELEASE_DISTANCE = 3.0D;
    /** Distance à parcourir depuis le point d'arrivée avant qu'une statue puisse détecter le joueur. */
    public static final double ARRIVAL_CLEARANCE = 3.0D;

    private record Arrival(ResourceKey<Level> dimension, Vec3 position) {}

    /** Statue -> joueurs déjà détectés (ou arrivés devant elle) qui ne se sont pas encore éloignés. */
    private static final Map<UUID, Set<UUID>> ENGAGED = new HashMap<>();
    /** Joueurs qui viennent d'arriver et doivent s'écarter avant toute détection. */
    private static final Map<UUID, Arrival> ARRIVALS = new HashMap<>();
    private static long ticks;

    private StatueProximityEvents() {}

    /** À appeler après chaque téléportation réussie par une statue. */
    public static void markArrival(ServerPlayer player) {
        ARRIVALS.put(player.getUUID(), new Arrival(player.level().dimension(), player.position()));
    }

    /** Un clic sur la statue vaut détection : pas de seconde ouverture tant que le joueur reste devant. */
    public static void markEngaged(GuideStatueEntity statue, ServerPlayer player) {
        ENGAGED.computeIfAbsent(statue.getUUID(), ignored -> new HashSet<>()).add(player.getUUID());
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) markArrival(player);
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) markArrival(player);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        ARRIVALS.remove(id);
        fr.citizen.statues.network.VoiceIntentHandler.forget(id);
        ENGAGED.values().forEach(set -> set.remove(id));
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (++ticks % 4 != 0) return;

        // 1) libère les joueurs qui se sont écartés de leur point d'arrivée
        ARRIVALS.entrySet().removeIf(entry -> {
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(entry.getKey());
            if (player == null) return true;
            Arrival arrival = entry.getValue();
            return player.level().dimension() != arrival.dimension()
                    || horizontalDistance(player.position(), arrival.position()) > ARRIVAL_CLEARANCE;
        });

        Set<UUID> seenStatues = new HashSet<>();
        for (var level : event.getServer().getAllLevels()) {
            if (level.players().isEmpty()) continue;
            for (var entity : level.getAllEntities()) {
                if (!(entity instanceof GuideStatueEntity statue)) continue;
                seenStatues.add(statue.getUUID());
                Set<UUID> engaged = ENGAGED.computeIfAbsent(statue.getUUID(), ignored -> new HashSet<>());
                var profile = StatueDataService.get().registry().get(statue.getProfileId()).orElse(null);
                if (profile == null || !profile.enabled()) {
                    engaged.clear();
                    continue;
                }

                AABB body = statue.getBoundingBox();
                AABB trigger = body.inflate(TRIGGER_DISTANCE, 1.0D, TRIGGER_DISTANCE);
                AABB release = body.inflate(RELEASE_DISTANCE, 2.0D, RELEASE_DISTANCE);

                // 2) un joueur sorti de la zone de libération pourra être détecté à son retour
                engaged.removeIf(id -> {
                    ServerPlayer player = event.getServer().getPlayerList().getPlayer(id);
                    return player == null || player.level() != level || !player.getBoundingBox().intersects(release);
                });

                // 3) détection à un bloc
                for (ServerPlayer player : level.getEntitiesOfClass(ServerPlayer.class, trigger)) {
                    if (player.isSpectator() || !player.isAlive()) continue;
                    if (!engaged.add(player.getUUID())) continue; // déjà détecté, il doit s'éloigner d'abord
                    if (ARRIVALS.containsKey(player.getUUID())) continue; // vient d'arriver : pas de déclenchement
                    if (!fr.citizen.statues.item.TeleportPowder.hasEnough(player)) {
                        player.displayClientMessage(fr.citizen.statues.item.TeleportPowder.missingMessage(), true);
                        continue;
                    }
                    PacketDistributor.sendToPlayer(player, new PlayerDestinationsPayload(
                            profile.id(), profile.name(), PlayerDestinationsPayload.encode(profile)));
                }
            }
        }
        ENGAGED.keySet().retainAll(seenStatues);
    }

    private static double horizontalDistance(Vec3 a, Vec3 b) {
        double dx = a.x - b.x, dz = a.z - b.z, dy = Math.abs(a.y - b.y);
        // une chute ou une montée importante compte aussi comme un déplacement
        return Math.max(Math.sqrt(dx * dx + dz * dz), dy > 4.0D ? ARRIVAL_CLEARANCE + 1 : 0);
    }
}
