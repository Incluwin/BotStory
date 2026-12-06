package server.agents.capabilities.movement;

/**
 * Tuning owned by navigation-level movement skills.
 *
 * <p>Graphs always describe possible skill movement. Each skill mode decides
 * whether those edges are ignored, compared in shadow, or actively executed.</p>
 */
public final class AgentMovementSkillConfig {
    public static final AgentMovementSkillMode TELEPORT_MODE = AgentMovementSkillMode.parse(
            config.AgentTuning.stringValue(
                    "server.agents.capabilities.movement.AgentMovementSkillConfig.TELEPORT_MODE"),
            "TELEPORT_MODE");
    public static final AgentMovementSkillMode FLASH_JUMP_MODE = AgentMovementSkillMode.parse(
            config.AgentTuning.stringValue(
                    "server.agents.capabilities.movement.AgentMovementSkillConfig.FLASH_JUMP_MODE"),
            "FLASH_JUMP_MODE");
    public static final int MIN_MP_RESERVE_PERCENT = config.AgentTuning.intValue(
            "server.agents.capabilities.movement.AgentMovementSkillConfig.MIN_MP_RESERVE_PERCENT");
    public static final long CAST_COOLDOWN_MS = config.AgentTuning.longValue(
            "server.agents.capabilities.movement.AgentMovementSkillConfig.CAST_COOLDOWN_MS");
    public static final boolean TRAINING_HOPS_ENABLED = config.AgentTuning.booleanValue(
            "server.agents.capabilities.movement.AgentMovementSkillConfig.TRAINING_HOPS_ENABLED");
    public static final boolean TRAINING_LINKS_ENABLED = config.AgentTuning.booleanValue(
            "server.agents.capabilities.movement.AgentMovementSkillConfig.TRAINING_LINKS_ENABLED");
    /** Teleport and Flash Jump both master at 20; graph edges are laid out for the mastered skill. */
    public static final int MASTER_LEVEL = 20;

    /**
     * The client's Flash Jump impulse by skill level, read from its own movement packets on 2026-12-06 (the values
     * are in the client, not in Skill.wz): 350 px/s sideways and 250 up at level 1, 430 and 290 at level 10, 550
     * and 350 at level 20. The graph's arc is the level-20 one, so these are shares of it; levels in between are
     * interpolated.
     */
    public static double flashJumpReach(int level) {
        return interpolate(level, 350.0, 430.0, 550.0) / 550.0;
    }

    /** The upward share of the level-20 impulse (see {@link #flashJumpReach}). */
    public static double flashJumpLift(int level) {
        return interpolate(level, 250.0, 290.0, 350.0) / 350.0;
    }

    private static double interpolate(int level, double atOne, double atTen, double atMaster) {
        int clamped = Math.clamp(level, 1, MASTER_LEVEL);
        return clamped <= 10 ? atOne + (clamped - 1) * (atTen - atOne) / 9.0
                : atTen + (clamped - 10) * (atMaster - atTen) / 10.0;
    }

    public static final int TELEPORT_RANGE_PX = config.AgentTuning.intValue(
            "server.agents.capabilities.movement.AgentMovementSkillConfig.TELEPORT_RANGE_PX");
    public static final int TELEPORT_Y_SNAP_PX = config.AgentTuning.intValue(
            "server.agents.capabilities.movement.AgentMovementSkillConfig.TELEPORT_Y_SNAP_PX");
    public static final int TELEPORT_EDGE_COST_MS = config.AgentTuning.intValue(
            "server.agents.capabilities.movement.AgentMovementSkillConfig.TELEPORT_EDGE_COST_MS");
    public static final float FLASH_JUMP_HORIZONTAL_SPEED_PXS = config.AgentTuning.floatValue(
            "server.agents.capabilities.movement.AgentMovementSkillConfig.FLASH_JUMP_HORIZONTAL_SPEED_PXS");
    public static final float FLASH_JUMP_UPWARD_SPEED_PXS = config.AgentTuning.floatValue(
            "server.agents.capabilities.movement.AgentMovementSkillConfig.FLASH_JUMP_UPWARD_SPEED_PXS");
    public static final int MAX_GRAPH_ANCHORS_PER_REGION = config.AgentTuning.intValue(
            "server.agents.capabilities.movement.AgentMovementSkillConfig.MAX_GRAPH_ANCHORS_PER_REGION");
    public static final long SHADOW_LOG_INTERVAL_MS = config.AgentTuning.longValue(
            "server.agents.capabilities.movement.AgentMovementSkillConfig.SHADOW_LOG_INTERVAL_MS");

    private AgentMovementSkillConfig() {
    }
}
