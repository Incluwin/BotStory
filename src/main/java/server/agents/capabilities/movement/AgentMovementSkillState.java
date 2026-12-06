package server.agents.capabilities.movement;

import server.agents.runtime.state.AgentCapabilityStateKey;

/** Session-local cast and airborne state for Agent movement skills. */
public final class AgentMovementSkillState {
    public static final AgentCapabilityStateKey<AgentMovementSkillState> STATE_KEY =
            new AgentCapabilityStateKey<>("movement.skills", AgentMovementSkillState.class,
                    AgentMovementSkillState::new);

    private long nextCastAtMs;
    private boolean flashJumpPending;
    private boolean flashJumpFired;
    private double flashJumpReach = 1.0;
    private double flashJumpLift = 1.0;
    private long lastShadowLogAtMs;

    public long nextCastAtMs() {
        return nextCastAtMs;
    }

    public void setNextCastAtMs(long nextCastAtMs) {
        this.nextCastAtMs = Math.max(0L, nextCastAtMs);
    }

    public boolean flashJumpPending() {
        return flashJumpPending;
    }

    public void setFlashJumpPending(boolean flashJumpPending) {
        this.flashJumpPending = flashJumpPending;
    }

    /** 1.0 = the mastered arc the graph's edges are laid out for; a training hop at a lower skill level is shorter. */
    public double flashJumpReach() {
        return flashJumpReach;
    }

    public void setFlashJumpReach(double flashJumpReach) {
        this.flashJumpReach = Math.clamp(flashJumpReach, 0.0, 1.0);
    }

    /** The upward share of the mastered impulse; 1.0 for a graph edge. */
    public double flashJumpLift() {
        return flashJumpLift;
    }

    public void setFlashJumpLift(double flashJumpLift) {
        this.flashJumpLift = Math.clamp(flashJumpLift, 0.0, 1.0);
    }

    public boolean flashJumpFired() {
        return flashJumpFired;
    }

    public void setFlashJumpFired(boolean flashJumpFired) {
        this.flashJumpFired = flashJumpFired;
    }

    public long lastShadowLogAtMs() {
        return lastShadowLogAtMs;
    }

    public void setLastShadowLogAtMs(long lastShadowLogAtMs) {
        this.lastShadowLogAtMs = Math.max(0L, lastShadowLogAtMs);
    }

    public void clearAirborneCast() {
        flashJumpPending = false;
        flashJumpFired = false;
        flashJumpReach = 1.0;
        flashJumpLift = 1.0;
    }
}
