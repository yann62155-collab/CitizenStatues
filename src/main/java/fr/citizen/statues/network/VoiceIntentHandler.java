package fr.citizen.statues.network;

import fr.citizen.statues.data.Destination;
import fr.citizen.statues.data.StatueDataService;
import fr.citizen.statues.data.StatueProfile;
import fr.citizen.statues.network.VoiceIntentResultPayload.Action;
import fr.citizen.statues.security.TeleportRequestService;
import fr.citizen.statues.voice.ConversationPrompts;
import fr.citizen.statues.voice.IntentMatcher;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Compréhension côté serveur des phrases prononcées devant une statue guide. */
public final class VoiceIntentHandler {
    /** Destination proposée au joueur et en attente de son « oui » ou « non ». */
    private record Pending(String statueId, String destinationId, long expiresAt) {}

    private static final long CONFIRM_TIMEOUT_MS = 30_000L;
    private static final Map<UUID, Pending> PENDING = new ConcurrentHashMap<>();

    private VoiceIntentHandler() {}

    private static void reply(ServerPlayer player, Action action, String message) {
        PacketDistributor.sendToPlayer(player, new VoiceIntentResultPayload(action, message));
    }

    public static void handle(VoiceIntentPayload payload, Player sender) {
        if (!(sender instanceof ServerPlayer player) || player.getServer() == null) return;
        var profile = StatueDataService.get().registry().get(payload.statueId()).orElse(null);
        if (profile == null || !profile.enabled()) {
            PENDING.remove(player.getUUID());
            reply(player, Action.UNAVAILABLE, "Ce guide n'est plus disponible.");
            return;
        }
        boolean close = !player.serverLevel().getEntitiesOfClass(
                fr.citizen.statues.entity.GuideStatueEntity.class,
                player.getBoundingBox().inflate(6.0D),
                statue -> payload.statueId().equals(statue.getProfileId())).isEmpty();
        if (!close) {
            PENDING.remove(player.getUUID());
            reply(player, Action.UNAVAILABLE, "Approche-toi du guide.");
            return;
        }

        // 1) réponse à une question « Tu veux aller à … ? »
        Pending pending = PENDING.remove(player.getUUID());
        if (pending != null && pending.statueId().equals(profile.id()) && pending.expiresAt() > System.currentTimeMillis()) {
            Destination proposed = profile.destinations().get(pending.destinationId());
            IntentMatcher.Answer answer = IntentMatcher.yesNo(payload.hypotheses());
            IntentMatcher.Result other = IntentMatcher.analyze(payload.hypotheses(), profile);
            if (other.understood() && proposed != null && !other.destination().id().equals(proposed.id())) {
                travel(player, profile, other.destination()); // « non, la taverne » : nouvelle destination claire
                return;
            }
            if (answer == IntentMatcher.Answer.YES && proposed != null && proposed.enabled()) {
                travel(player, profile, proposed);
                return;
            }
            if (answer == IntentMatcher.Answer.NO) {
                reply(player, Action.RETRY, "D'accord. Redis le nom de ta destination, ou dis « menu ».");
                return;
            }
            // ni oui ni non : la phrase est traitée comme une nouvelle demande ci-dessous
        }

        // 2) nouvelle demande
        IntentMatcher.Result result = IntentMatcher.analyze(payload.hypotheses(), profile);
        switch (result.command()) {
            case CANCEL -> {
                reply(player, Action.CANCELLED, "D'accord. Bonne route !");
                return;
            }
            case MENU -> {
                reply(player, Action.OPEN_MENU, "Voici la liste des lieux disponibles.");
                return;
            }
            default -> { }
        }
        if (result.understood()) {
            travel(player, profile, result.destination());
            return;
        }
        IntentMatcher.Candidate guess = result.toConfirm();
        if (guess != null) {
            PENDING.put(player.getUUID(), new Pending(profile.id(), guess.destination().id(),
                    System.currentTimeMillis() + CONFIRM_TIMEOUT_MS));
            reply(player, Action.CONFIRM, "Tu veux aller à « " + guess.destination().name() + " » ? Dis « oui » ou « non ».");
            return;
        }
        List<Destination> available = profile.destinations().values().stream().filter(Destination::enabled)
                .sorted(Comparator.comparing(Destination::name, String.CASE_INSENSITIVE_ORDER)).toList();
        reply(player, Action.RETRY, ConversationPrompts.forMisunderstanding(result, available));
    }

    private static void travel(ServerPlayer player, StatueProfile profile, Destination destination) {
        var outcome = TeleportRequestService.request(player, player.getServer(), profile.id(), destination.id(),
                System.currentTimeMillis());
        switch (outcome) {
            case TELEPORTED -> reply(player, Action.TELEPORTED, "En route pour " + destination.name() + ". Bon voyage !");
            case NO_POWDER -> reply(player, Action.UNAVAILABLE,
                    fr.citizen.statues.item.TeleportPowder.missingMessage().getString());
            case COOLDOWN -> reply(player, Action.RETRY, "J'ai compris « " + destination.name()
                    + " ». Attends quelques secondes avant de repartir, puis redis-le.");
            default -> reply(player, Action.UNAVAILABLE, "J'ai compris « " + destination.name()
                    + " », mais je ne peux pas t'y envoyer pour l'instant. Utilise le menu ou préviens un administrateur.");
        }
    }

    public static void forget(UUID player) {
        PENDING.remove(player);
    }
}
