package server.agents.capabilities.navigation;

import client.Character;
import client.Skill;
import client.SkillFactory;
import constants.skills.BlazeWizard;
import constants.skills.Cleric;
import constants.skills.Evan;
import constants.skills.FPWizard;
import constants.skills.Hermit;
import constants.skills.ILWizard;
import constants.skills.NightWalker;
import server.agents.capabilities.movement.AgentMovementSkillConfig;
import server.agents.capabilities.movement.AgentMovementSkillStateRuntime;
import server.agents.capabilities.partyquest.lpq.AgentLpqMovementSkillPolicy;
import server.agents.capabilities.expedition.cwkpq.AgentCwkpqMovementSkillPolicy;
import server.agents.capabilities.expedition.gpq.AgentGpqMovementSkillPolicy;
import server.agents.capabilities.partyquest.rjpq.AgentRjpqMovementSkillPolicy;
import server.agents.runtime.AgentRuntimeEntry;
import server.maps.FieldLimit;

/**
 * Eligibility policy for navigation-level movement skills.
 *
 * <p>The graph describes possible skill movement. This policy decides whether
 * one Agent may see or execute a specific skill edge.</p>
 */
public final class AgentMovementSkillPolicy {
    private static final int[] TELEPORT_SKILL_IDS = {
            FPWizard.TELEPORT,
            ILWizard.TELEPORT,
            Cleric.TELEPORT,
            BlazeWizard.TELEPORT,
            Evan.TELEPORT
    };
    private static final int[] FLASH_JUMP_SKILL_IDS = {
            Hermit.FLASH_JUMP,
            NightWalker.FLASH_JUMP
    };

    private AgentMovementSkillPolicy() {
    }

    /** Diagnostic: how the movement stack treats this skill for {@code agent}, or null when it is not a movement skill it knows. */
    public static String movementSkillSupport(Character agent, int skillId) {
        AgentNavigationGraph.EdgeType type = null;
        for (int id : TELEPORT_SKILL_IDS) {
            if (id == skillId) type = AgentNavigationGraph.EdgeType.TELEPORT;
        }
        for (int id : FLASH_JUMP_SKILL_IDS) {
            if (id == skillId) type = AgentNavigationGraph.EdgeType.FLASH_JUMP;
        }
        if (type == null) {
            return null;
        }
        boolean eligible = baseEligibility(agent, type);
        return (eligible ? "eligible" : "not eligible (map limit or skill missing)")
                + "; mode=" + mode(type) + (activeModeAllowed(agent, type) ? " (active routing)" : " (not routed actively)");
    }

    public static boolean isSkillEdge(AgentNavigationGraph.Edge edge) {
        return edge != null && (edge.type == AgentNavigationGraph.EdgeType.TELEPORT
                || edge.type == AgentNavigationGraph.EdgeType.FLASH_JUMP);
    }

    public static boolean canUseActivePath(Character agent, AgentNavigationGraph.Edge edge) {
        return switch (edge.type) {
            case TELEPORT -> activeModeAllowed(agent, edge.type)
                    && baseEligibility(agent, edge)
                    && affordableWithReserve(agent, edge);
            case FLASH_JUMP -> activeModeAllowed(agent, edge.type)
                    && baseEligibility(agent, edge)
                    && affordableWithReserve(agent, edge);
            default -> true;
        };
    }

    public static boolean canUseShadowPath(Character agent, AgentNavigationGraph.Edge edge) {
        return !isSkillEdge(edge) || (mode(edge.type).visibleToShadowRouting()
                && baseEligibility(agent, edge));
    }

    public static boolean canUseAnyActiveMovementSkill(Character agent) {
        return (activeModeAllowed(agent, AgentNavigationGraph.EdgeType.TELEPORT)
                && activeEligibility(agent, AgentNavigationGraph.EdgeType.TELEPORT))
                || (activeModeAllowed(agent, AgentNavigationGraph.EdgeType.FLASH_JUMP)
                && activeEligibility(agent, AgentNavigationGraph.EdgeType.FLASH_JUMP));
    }

    public static boolean canUseAnyShadowMovementSkill(Character agent) {
        return (AgentMovementSkillConfig.TELEPORT_MODE.visibleToShadowRouting()
                && baseEligibility(agent, AgentNavigationGraph.EdgeType.TELEPORT))
                || (AgentMovementSkillConfig.FLASH_JUMP_MODE.visibleToShadowRouting()
                && baseEligibility(agent, AgentNavigationGraph.EdgeType.FLASH_JUMP));
    }

    public static boolean shouldCompareShadowMovementSkill(Character agent) {
        return (AgentMovementSkillConfig.TELEPORT_MODE.shadowOnly()
                && baseEligibility(agent, AgentNavigationGraph.EdgeType.TELEPORT))
                || (AgentMovementSkillConfig.FLASH_JUMP_MODE.shadowOnly()
                && baseEligibility(agent, AgentNavigationGraph.EdgeType.FLASH_JUMP));
    }

    /**
     * A hop toward a monster on the Agent's own platform while it trains (AgentGrindMovementSkillHopService). Never
     * inside an event instance or on a map whose party quest authors its own skill edges: there only the run's
     * own members may use the skill, on the routes that quest lays out.
     */
    public static boolean canHopOnTrainingField(AgentRuntimeEntry entry, Character agent,
                                                AgentNavigationGraph.EdgeType edgeType, long nowMs) {
        return AgentMovementSkillConfig.TRAINING_HOPS_ENABLED
                && entry != null && agent != null && agent.getMap() != null
                && agent.getEventInstance() == null
                && !authoredByPartyQuest(agent.getMap().getId())
                && activeEligibility(agent, edgeType)
                && AgentMovementSkillStateRuntime.castReady(entry, nowMs);
    }

    /** How far this Agent's Flash Jump carries compared with a mastered one (0..1). */
    static double flashJumpReach(Character agent) {
        int skillId = skillId(agent, AgentNavigationGraph.EdgeType.FLASH_JUMP);
        return skillId == 0 ? 1.0 : AgentMovementSkillConfig.flashJumpReach(agent.getSkillLevel(skillId));
    }

    /** The upward share of a mastered Flash Jump's impulse at this Agent's skill level (0..1). */
    static double flashJumpLift(Character agent) {
        int skillId = skillId(agent, AgentNavigationGraph.EdgeType.FLASH_JUMP);
        return skillId == 0 ? 1.0 : AgentMovementSkillConfig.flashJumpLift(agent.getSkillLevel(skillId));
    }

    /** A hop is for a walk at about the Agent's own height; another level is the route's business. */
    static int hopHeightTolerancePx() {
        return AgentMovementSkillConfig.TELEPORT_Y_SNAP_PX;
    }

    /** Ordinary maps get skill edges too (see {@link #trainingLinkAllowed}); the party-quest maps keep their own. */
    public static boolean authorsTrainingLinks(int mapId) {
        return AgentMovementSkillConfig.TRAINING_LINKS_ENABLED && !authoredByPartyQuest(mapId);
    }

    /**
     * Crossing between platforms with the skill on an ordinary map: outside any event instance, off the party-quest
     * maps, and only with the skill mastered, because a graph edge is laid out for the mastered range and arc.
     */
    static boolean trainingLinkAllowed(Character agent, AgentNavigationGraph.EdgeType edgeType) {
        if (!AgentMovementSkillConfig.TRAINING_LINKS_ENABLED || agent == null || agent.getMap() == null
                || agent.getEventInstance() != null || authoredByPartyQuest(agent.getMap().getId())) {
            return false;
        }
        int skillId = skillId(agent, edgeType);
        return skillId != 0 && agent.getSkillLevel(skillId) >= AgentMovementSkillConfig.MASTER_LEVEL;
    }

    static boolean authoredByPartyQuest(int mapId) {
        return AgentLpqMovementSkillPolicy.authorsTeleportEdges(mapId)
                || AgentRjpqMovementSkillPolicy.authorsTeleportEdges(mapId)
                || AgentCwkpqMovementSkillPolicy.authorsTeleportEdges(mapId)
                || AgentCwkpqMovementSkillPolicy.authorsFlashJumpEdges(mapId)
                || AgentGpqMovementSkillPolicy.authorsTeleportEdges(mapId)
                || AgentGpqMovementSkillPolicy.authorsFlashJumpEdges(mapId);
    }

    public static boolean canExecute(AgentRuntimeEntry entry,
                                     Character agent,
                                     AgentNavigationGraph.Edge edge,
                                     long nowMs) {
        return entry != null
                && canUseActivePath(agent, edge)
                && AgentMovementSkillStateRuntime.castReady(entry, nowMs);
    }

    public static int skillId(Character agent, AgentNavigationGraph.EdgeType edgeType) {
        int[] ids = switch (edgeType) {
            case TELEPORT -> TELEPORT_SKILL_IDS;
            case FLASH_JUMP -> FLASH_JUMP_SKILL_IDS;
            default -> new int[0];
        };
        if (agent == null) {
            return 0;
        }
        for (int id : ids) {
            if (agent.getSkillLevel(id) > 0) {
                return id;
            }
        }
        return 0;
    }

    public static int mpCost(Character agent, AgentNavigationGraph.EdgeType edgeType) {
        int skillId = skillId(agent, edgeType);
        if (skillId == 0) {
            return Integer.MAX_VALUE;
        }
        Skill skill = SkillFactory.getSkill(skillId);
        int level = agent.getSkillLevel(skillId);
        return skill == null || level <= 0 ? Integer.MAX_VALUE : Math.max(0, skill.getEffect(level).getMpCon());
    }

    private static boolean baseEligibility(Character agent, AgentNavigationGraph.Edge edge) {
        return baseEligibility(agent, edge.type);
    }

    private static server.agents.capabilities.movement.AgentMovementSkillMode mode(
            AgentNavigationGraph.EdgeType edgeType) {
        return switch (edgeType) {
            case TELEPORT -> AgentMovementSkillConfig.TELEPORT_MODE;
            case FLASH_JUMP -> AgentMovementSkillConfig.FLASH_JUMP_MODE;
            default -> throw new IllegalArgumentException("Not a movement-skill edge: " + edgeType);
        };
    }

    private static boolean activeModeAllowed(Character agent,
                                             AgentNavigationGraph.EdgeType edgeType) {
        return switch (edgeType) {
            case TELEPORT -> AgentMovementSkillConfig.TELEPORT_MODE.active()
                    || trainingLinkAllowed(agent, edgeType)
                    || AgentLpqMovementSkillPolicy.allowsActiveTeleport(agent)
                    || AgentRjpqMovementSkillPolicy.allowsActiveTeleport(agent)
                    || AgentCwkpqMovementSkillPolicy.allowsActiveTeleport(agent)
                    || AgentGpqMovementSkillPolicy.allowsActiveTeleport(agent);
            case FLASH_JUMP -> AgentMovementSkillConfig.FLASH_JUMP_MODE.active()
                    || trainingLinkAllowed(agent, edgeType)
                    || AgentCwkpqMovementSkillPolicy.allowsActiveFlashJump(agent)
                    || AgentGpqMovementSkillPolicy.allowsActiveFlashJump(agent);
            default -> false;
        };
    }

    private static boolean baseEligibility(Character agent, AgentNavigationGraph.EdgeType edgeType) {
        return agent != null
                && agent.getMap() != null
                && !FieldLimit.MOVEMENTSKILLS.check(agent.getMap().getFieldLimit())
                && skillId(agent, edgeType) != 0;
    }

    private static boolean activeEligibility(Character agent, AgentNavigationGraph.EdgeType edgeType) {
        return baseEligibility(agent, edgeType)
                && affordableWithReserve(agent, edgeType);
    }

    private static boolean affordableWithReserve(Character agent, AgentNavigationGraph.Edge edge) {
        return affordableWithReserve(agent, edge.type);
    }

    private static boolean affordableWithReserve(Character agent,
                                                 AgentNavigationGraph.EdgeType edgeType) {
        int cost = mpCost(agent, edgeType);
        if (cost == Integer.MAX_VALUE || agent.getMaxMp() <= 0) {
            return false;
        }
        int reserve = (int) Math.ceil(agent.getMaxMp()
                * Math.clamp(AgentMovementSkillConfig.MIN_MP_RESERVE_PERCENT, 0, 100) / 100.0);
        return agent.getMp() - cost >= reserve;
    }
}
