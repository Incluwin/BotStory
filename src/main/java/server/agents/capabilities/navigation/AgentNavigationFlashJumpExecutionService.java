package server.agents.capabilities.navigation;

import client.Character;
import server.agents.capabilities.movement.AgentClimbStateRuntime;
import server.agents.capabilities.movement.AgentJumpActionService;
import server.agents.capabilities.movement.AgentMovementKinematicsService;
import server.agents.capabilities.movement.AgentMovementSkillState;
import server.agents.capabilities.movement.AgentMovementSkillStateRuntime;
import server.agents.capabilities.movement.AgentMovementStateRuntime;
import server.agents.runtime.AgentRuntimeEntry;

import java.awt.Point;

/** Starts the normal jump phase of one validated Flash Jump graph edge. */
public final class AgentNavigationFlashJumpExecutionService {
    private AgentNavigationFlashJumpExecutionService() {
    }

    /** A training hop along the Agent's own platform: no edge, the same jump and mid-air cast. */
    static boolean tryTrainingHop(AgentRuntimeEntry entry, Character agent, Point origin, int direction, int gap,
                                  long nowMs) {
        if (AgentMovementStateRuntime.inAir(entry) || AgentClimbStateRuntime.climbing(entry)) {
            return false;
        }
        double reach = AgentMovementSkillPolicy.flashJumpReach(agent);   // shorter and lower below the master level
        double lift = AgentMovementSkillPolicy.flashJumpLift(agent);
        Point landing = AgentNavigationGraphService.flashJumpLandingPoint(
                agent.getMap(), origin, direction, AgentMovementStateRuntime.movementProfile(entry), reach, lift);
        if (landing == null
                || Math.abs(landing.y - origin.y) > AgentMovementSkillPolicy.hopHeightTolerancePx()
                || Math.abs(landing.x - origin.x) > gap
                || !agent.applyHpMpChange(0, 0,
                -AgentMovementSkillPolicy.mpCost(agent, AgentNavigationGraph.EdgeType.FLASH_JUMP))) {
            return false;
        }
        AgentJumpActionService.initiateJump(entry, agent, direction * AgentMovementKinematicsService.walkStep(
                agent.getMap(), AgentMovementStateRuntime.movementProfile(entry)));
        AgentMovementSkillState state = AgentMovementSkillStateRuntime.state(entry);
        state.setFlashJumpReach(reach);
        state.setFlashJumpLift(lift);
        state.setFlashJumpPending(true);
        state.setFlashJumpFired(false);
        AgentMovementSkillStateRuntime.recordCast(entry, nowMs);
        return true;
    }

    public static boolean tryExecuteFlashJump(AgentNavigationGraph graph,
                                              AgentRuntimeEntry entry,
                                              Character agent,
                                              AgentNavigationGraph.Edge edge) {
        if (AgentMovementStateRuntime.inAir(entry) || AgentClimbStateRuntime.climbing(entry)) {
            return false;
        }
        Point position = agent.getPosition();
        int launchX = AgentNavigationWaypointService.selectJumpLaunchX(entry, graph, edge);
        int tolerance = Math.max(1, AgentMovementKinematicsService.walkStep(
                agent.getMap(), AgentMovementStateRuntime.movementProfile(entry)));
        if (!AgentNavigationEdgeReadinessService.canExecuteSelectedJumpFromCurrentPosition(
                graph, position, edge, launchX, tolerance)) {
            AgentNavigationDebugStateRuntime.setLastEdgeBlockReason(entry, "flash-jump-pos");
            return false;
        }

        long nowMs = System.currentTimeMillis();
        if (!AgentMovementSkillPolicy.canExecute(entry, agent, edge, nowMs)) {
            AgentNavigationDebugStateRuntime.setLastEdgeBlockReason(entry, "flash-jump-policy");
            return false;
        }
        int mpCost = AgentMovementSkillPolicy.mpCost(agent, edge.type);
        if (!agent.applyHpMpChange(0, 0, -mpCost)) {
            return false;
        }

        AgentNavigationDebugStateRuntime.clearLastEdgeBlockReason(entry);
        AgentNavigationEdgeExecutionStateService.setEdgeExecutionTarget(entry, edge);
        AgentJumpActionService.initiateJump(entry, agent, edge.launchStepX);
        AgentMovementSkillState state = AgentMovementSkillStateRuntime.state(entry);
        state.setFlashJumpReach(1.0);   // an edge is laid out for the mastered arc
        state.setFlashJumpLift(1.0);
        state.setFlashJumpPending(true);
        state.setFlashJumpFired(false);
        AgentMovementSkillStateRuntime.recordCast(entry, nowMs);
        return true;
    }
}
