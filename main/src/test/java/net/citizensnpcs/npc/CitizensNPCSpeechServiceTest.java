package net.citizensnpcs.npc;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import org.bukkit.entity.Player;
import org.junit.Test;

import net.citizensnpcs.api.ai.speech.SpeechContext;
import net.citizensnpcs.api.npc.NPC;

public class CitizensNPCSpeechServiceTest {
    @Test
    public void privateDeliveryFlagIsSetOnlyDuringSpeak() {
        CitizensNPCSpeechService service = new CitizensNPCSpeechService();
        NPC npc = mock(NPC.class);
        Player player = mock(Player.class);
        doAnswer(invocation -> {
            assertTrue(service.isPrivateDelivery());
            return null;
        }).when(npc).speak(org.mockito.ArgumentMatchers.any(SpeechContext.class));

        assertFalse(service.isPrivateDelivery());
        service.speakPrivate(npc, player, "hello");
        assertFalse(service.isPrivateDelivery());
    }
}
