package server.agents.capabilities.combat;

import client.Character;
import server.agents.capabilities.movement.AgentClimbStateRuntime;
import server.agents.capabilities.movement.AgentJumpActionService;
import server.agents.capabilities.movement.AgentJumpLanding;
import server.agents.capabilities.movement.AgentJumpProbeService;
import server.agents.capabilities.movement.AgentMovementBroadcastService;
import server.agents.capabilities.movement.AgentMovementKinematicsService;
import server.agents.capabilities.movement.AgentMovementPoseService;
import server.agents.capabilities.movement.AgentMovementSkillConfig;
import server.agents.capabilities.movement.AgentMovementSkillState;
import server.agents.capabilities.movement.AgentMovementSkillStateRuntime;
import server.agents.capabilities.movement.AgentMovementStateResetService;
import server.agents.capabilities.movement.AgentMovementStateRuntime;
import server.agents.capabilities.navigation.AgentMovementSkillLandingService;
import server.agents.capabilities.navigation.AgentMovementSkillPolicy;
import server.agents.capabilities.navigation.AgentNavigationGraph;
import server.agents.runtime.AgentRuntimeEntry;

import java.awt.Point;

/**
 * A training Agent closes on a monster on its own platform the way a player does: a mage Teleports, a thief Flash
 * Jumps. The navigation graph only ever links different platforms, and the walk-in to a target on the Agent's own
 * platform never consults it, so without this an Agent walks every pixel between monsters (user, 2026-12-06).
 * A hop is taken only when it does not overshoot where the Agent was walking to and lands at about the same height.
 */
public final class AgentGrindMovementSkillHopService {
    private AgentGrindMovementSkillHopService() {
    }

    /** True when the Agent hopped this tick (the tick is spent). */
    public static boolean tryHop(AgentRuntimeEntry entry, Character agent, Point agentPosition, Point walkTarget) {
        if (!AgentMovementSkillConfig.TRAINING_HOPS_ENABLED || entry == null || agent == null
                || agentPosition == null || walkTarget == null || agent.getMap() == null
                || AgentMovementStateRuntime.inAir(entry) || AgentClimbStateRuntime.climbing(entry)) {
            return false;
        }
        int gap = walkTarget.x - agentPosition.x;
        int direction = Integer.signum(gap);
        // another height is the route's business, not a hop's
        if (direction == 0 || Math.abs(walkTarget.y - agentPosition.y) > AgentMovementSkillConfig.TELEPORT_Y_SNAP_PX) {
            return false;
        }
        long nowMs = System.currentTimeMillis();
        if (AgentMovementSkillPolicy.canHopOnTrainingField(entry, agent, AgentNavigationGraph.EdgeType.TELEPORT, nowMs)) {
            return teleport(entry, agent, agentPosition, direction, Math.abs(gap), nowMs);
        }
        if (AgentMovementSkillPolicy.canHopOnTrainingField(entry, agent, AgentNavigationGraph.EdgeType.FLASH_JUMP, nowMs)) {
            return flashJump(entry, agent, agentPosition, direction, Math.abs(gap), nowMs);
        }
        return false;
    }

    private static boolean teleport(AgentRuntimeEntry entry, Character agent, Point origin, int direction, int gap,
                                    long nowMs) {
        if (gap < AgentMovementSkillConfig.TELEPORT_RANGE_PX) {
            return false;
        }
        AgentMovementSkillLandingService.Landing landing =
                AgentMovementSkillLandingService.resolveTeleportLanding(agent.getMap(), origin, direction, 0);
        if (landing == null
                || !agent.applyHpMpChange(0, 0, -AgentMovementSkillPolicy.mpCost(agent, AgentNavigationGraph.EdgeType.TELEPORT))) {
            return false;
        }
        Point from = new Point(origin);
        AgentMovementPoseService.teleportTo(entry, agent, landing.point());
        AgentMovementSkillStateRuntime.recordCast(entry, nowMs);
        AgentMovementBroadcastService.broadcastTeleport(entry, from, landing.point());
        AgentMovementStateResetService.clearNavigationState(entry);
        return true;
    }

    private static boolean flashJump(AgentRuntimeEntry entry, Character agent, Point origin, int direction, int gap,
                                     long nowMs) {
        AgentJumpLanding landing = AgentJumpProbeService.simulateFlashJumpLanding(
                agent.getMap(), origin, direction, AgentMovementStateRuntime.movementProfile(entry));
        if (landing == null
                || Math.abs(landing.point().y - origin.y) > AgentMovementSkillConfig.TELEPORT_Y_SNAP_PX
                || Math.abs(landing.point().x - origin.x) > gap
                || !agent.applyHpMpChange(0, 0, -AgentMovementSkillPolicy.mpCost(agent, AgentNavigationGraph.EdgeType.FLASH_JUMP))) {
            return false;
        }
        AgentJumpActionService.initiateJump(entry, agent, direction * AgentMovementKinematicsService.walkStep(
                agent.getMap(), AgentMovementStateRuntime.movementProfile(entry)));
        AgentMovementSkillState state = AgentMovementSkillStateRuntime.state(entry);
        state.setFlashJumpPending(true);
        state.setFlashJumpFired(false);
        AgentMovementSkillStateRuntime.recordCast(entry, nowMs);
        return true;
    }
}
