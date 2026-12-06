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
     * How far a Flash Jump of this level carries compared with a mastered one. Measured in the client on
     * 2026-12-06: it adds about 60 px at level 1, 100 px at level 10 and 170 px at level 20.
     */
    public static double flashJumpReach(int level) {
        int clamped = Math.clamp(level, 1, MASTER_LEVEL);
        double px = clamped <= 10 ? 60.0 + (clamped - 1) * (100.0 - 60.0) / 9.0
                : 100.0 + (clamped - 10) * (170.0 - 100.0) / 10.0;
        return px / 170.0;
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
