package net.citizensnpcs.npc;

import java.util.EnumMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.bukkit.plugin.Plugin;

import net.citizensnpcs.api.npc.NPC;
import net.citizensnpcs.api.npc.NPCBehaviorChannel;
import net.citizensnpcs.api.npc.NPCBehaviorLease;
import net.citizensnpcs.api.npc.NPCBehaviorService;

public class CitizensNPCBehaviorService implements NPCBehaviorService {
    private static volatile CitizensNPCBehaviorService INSTANCE;

    private final Map<UUID, EnumMap<NPCBehaviorChannel, Lease>> leases = new ConcurrentHashMap<>();

    public CitizensNPCBehaviorService() {
        INSTANCE = this;
    }

    public static CitizensNPCBehaviorService get() {
        return INSTANCE;
    }

    public static boolean isChannelHeld(NPC npc, NPCBehaviorChannel channel) {
        CitizensNPCBehaviorService service = INSTANCE;
        return service != null && service.isHeld(npc, channel);
    }

    @Override
    public synchronized NPCBehaviorLease acquire(NPC npc, NPCBehaviorChannel channel, Plugin owner) {
        Objects.requireNonNull(npc, "npc");
        Objects.requireNonNull(channel, "channel");
        Objects.requireNonNull(owner, "owner");
        EnumMap<NPCBehaviorChannel, Lease> npcLeases = leases.computeIfAbsent(npc.getUniqueId(),
                ignored -> new EnumMap<>(NPCBehaviorChannel.class));
        if (isHeld(npc, channel))
            return null;
        Lease lease = new Lease(npc, channel, owner);
        npcLeases.put(channel, lease);
        if (channel == NPCBehaviorChannel.MOVEMENT || channel == NPCBehaviorChannel.SCENE) {
            if (npc.isSpawned() && npc.getNavigator().isNavigating()) {
                npc.getNavigator().setPaused(true);
            }
        }
        return lease;
    }

    @Override
    public boolean isHeld(NPC npc, NPCBehaviorChannel channel) {
        if (npc == null || channel == null)
            return false;
        EnumMap<NPCBehaviorChannel, Lease> npcLeases = leases.get(npc.getUniqueId());
        if (npcLeases == null)
            return false;
        if (isActive(npcLeases.get(NPCBehaviorChannel.SCENE)))
            return channel == NPCBehaviorChannel.SCENE || channel == NPCBehaviorChannel.MOVEMENT
                    || channel == NPCBehaviorChannel.LOOK;
        if (channel == NPCBehaviorChannel.SCENE) {
            return isActive(npcLeases.get(NPCBehaviorChannel.MOVEMENT))
                    || isActive(npcLeases.get(NPCBehaviorChannel.LOOK));
        }
        return isActive(npcLeases.get(channel));
    }

    @Override
    public NPCBehaviorLease getLease(NPC npc, NPCBehaviorChannel channel) {
        if (npc == null || channel == null)
            return null;
        EnumMap<NPCBehaviorChannel, Lease> npcLeases = leases.get(npc.getUniqueId());
        if (npcLeases == null)
            return null;
        Lease lease = npcLeases.get(channel);
        return isActive(lease) ? lease : null;
    }

    @Override
    public synchronized void releaseAll(Plugin owner) {
        if (owner == null)
            return;
        for (EnumMap<NPCBehaviorChannel, Lease> npcLeases : leases.values()) {
            for (Lease lease : npcLeases.values()) {
                if (lease != null && owner.equals(lease.owner)) {
                    lease.close();
                }
            }
        }
        prune();
    }

    @Override
    public synchronized void releaseAll(NPC npc) {
        if (npc == null)
            return;
        EnumMap<NPCBehaviorChannel, Lease> npcLeases = leases.remove(npc.getUniqueId());
        if (npcLeases == null)
            return;
        for (Lease lease : npcLeases.values()) {
            if (lease != null) {
                lease.active = false;
            }
        }
        if (npc.isSpawned() && npc.getNavigator().isPaused()) {
            npc.getNavigator().setPaused(false);
        }
    }

    private static boolean isActive(Lease lease) {
        return lease != null && lease.active;
    }

    private synchronized void prune() {
        Iterator<Map.Entry<UUID, EnumMap<NPCBehaviorChannel, Lease>>> iterator = leases.entrySet().iterator();
        while (iterator.hasNext()) {
            EnumMap<NPCBehaviorChannel, Lease> npcLeases = iterator.next().getValue();
            npcLeases.values().removeIf(lease -> lease == null || !lease.active);
            if (npcLeases.isEmpty()) {
                iterator.remove();
            }
        }
    }

    private final class Lease implements NPCBehaviorLease {
        private volatile boolean active = true;
        private final NPCBehaviorChannel channel;
        private final NPC npc;
        private final Plugin owner;

        private Lease(NPC npc, NPCBehaviorChannel channel, Plugin owner) {
            this.npc = npc;
            this.channel = channel;
            this.owner = owner;
        }

        @Override
        public NPCBehaviorChannel getChannel() {
            return channel;
        }

        @Override
        public NPC getNPC() {
            return npc;
        }

        @Override
        public Plugin getOwner() {
            return owner;
        }

        @Override
        public boolean isActive() {
            return active;
        }

        @Override
        public synchronized void close() {
            if (!active)
                return;
            active = false;
            EnumMap<NPCBehaviorChannel, Lease> npcLeases = leases.get(npc.getUniqueId());
            if (npcLeases != null) {
                Lease current = npcLeases.get(channel);
                if (current == this) {
                    npcLeases.remove(channel);
                }
                if (npcLeases.isEmpty()) {
                    leases.remove(npc.getUniqueId());
                }
            }
            if ((channel == NPCBehaviorChannel.MOVEMENT || channel == NPCBehaviorChannel.SCENE) && npc.isSpawned()
                    && npc.getNavigator().isPaused() && !isHeld(npc, NPCBehaviorChannel.MOVEMENT)) {
                npc.getNavigator().setPaused(false);
            }
        }
    }
}
