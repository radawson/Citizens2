package net.citizensnpcs.api.npc;

import org.bukkit.entity.Player;

import net.citizensnpcs.api.ai.speech.SpeechContext;

/**
 * Speech delivery helpers for companion plugins. Registered with Bukkit's {@link org.bukkit.plugin.ServicesManager}.
 */
public interface NPCSpeechService {
    /**
     * Speaks to a single player without sending the message to bystanders, regardless of
     * {@code chat.bystanders-hear-targeted-chat}.
     */
    void speakPrivate(NPC npc, Player recipient, String message);

    /**
     * Speaks using the given context. When {@code privateDelivery} is true, bystanders never receive the message.
     */
    void speak(NPC npc, SpeechContext context, boolean privateDelivery);

    /**
     * @return whether the current thread is delivering private speech
     */
    boolean isPrivateDelivery();
}
