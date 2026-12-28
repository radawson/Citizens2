package net.citizensnpcs.npc;

import java.util.Objects;

import org.bukkit.entity.Player;

import net.citizensnpcs.api.ai.speech.SpeechContext;
import net.citizensnpcs.api.npc.NPC;
import net.citizensnpcs.api.npc.NPCSpeechService;

public class CitizensNPCSpeechService implements NPCSpeechService {
    private static final ThreadLocal<Boolean> PRIVATE = ThreadLocal.withInitial(() -> Boolean.FALSE);
    private static volatile CitizensNPCSpeechService INSTANCE;

    public CitizensNPCSpeechService() {
        INSTANCE = this;
    }

    public static CitizensNPCSpeechService get() {
        return INSTANCE;
    }

    public static boolean isPrivate() {
        return Boolean.TRUE.equals(PRIVATE.get());
    }

    @Override
    public void speakPrivate(NPC npc, Player recipient, String message) {
        Objects.requireNonNull(npc, "npc");
        Objects.requireNonNull(recipient, "recipient");
        Objects.requireNonNull(message, "message");
        speak(npc, new SpeechContext(message, recipient), true);
    }

    @Override
    public void speak(NPC npc, SpeechContext context, boolean privateDelivery) {
        Objects.requireNonNull(npc, "npc");
        Objects.requireNonNull(context, "context");
        boolean previous = isPrivateDelivery();
        PRIVATE.set(privateDelivery || previous);
        try {
            npc.speak(context);
        } finally {
            PRIVATE.set(previous);
        }
    }

    @Override
    public boolean isPrivateDelivery() {
        return isPrivate();
    }
}
