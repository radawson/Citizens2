package net.citizensnpcs.api.npc;

/**
 * Independent control channels that companion plugins can lease so built-in traits do not override them.
 */
public enum NPCBehaviorChannel {
    /**
     * Pathing, waypoints, follow, and other movement.
     */
    MOVEMENT,
    /**
     * Head and body rotation, including {@code LookClose}.
     */
    LOOK,
    /**
     * Combined movement and look control, used by conversations and scripted scenes.
     */
    SCENE
}
