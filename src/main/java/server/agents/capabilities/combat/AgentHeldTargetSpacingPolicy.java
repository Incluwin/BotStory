package server.agents.capabilities.combat;

import client.status.MonsterStatus;
import server.agents.capabilities.combat.data.AgentMobHitboxProvider;
import server.life.Monster;

import java.awt.Point;
import java.awt.Rectangle;

/**
 * Where a ranged or magic Agent measures its spacing from when its target is stunned, frozen or webbed.
 *
 * <p>Spacing is measured from a monster's position, which is the middle of its body. A held monster still hurts
 * on contact and no longer walks away, so an Agent standing 80 px from the middle of a body 67 px wide either
 * side kept being hit by the monster it had just frozen (live trials 2026-12-09: 38 of a mage's 80 hits under
 * Cold Beam came from a frozen monster). For a held target the spacing point is the edge of its body nearest
 * the Agent, so the existing retreat band and retreat step keep the Agent clear of the body itself. A player
 * steps back from what they froze; a monster that is still walking is left to the ordinary spacing.</p>
 */
public final class AgentHeldTargetSpacingPolicy {
    public static final boolean ENABLED = config.AgentTuning.booleanValue(
            "server.agents.capabilities.combat.AgentHeldTargetSpacingPolicy.ENABLED");

    private AgentHeldTargetSpacingPolicy() {
    }

    /** {@code targetPosition}, or for a held target the point of its body nearest the Agent. */
    public static Point spacingPosition(Point agentPosition, Monster target, Point targetPosition) {
        if (!ENABLED || target == null || !held(target)) {
            return targetPosition;
        }
        return spacingPosition(agentPosition, targetPosition, AgentMobHitboxProvider.getInstance().getMobBounds(target));
    }

    static Point spacingPosition(Point agentPosition, Point targetPosition, Rectangle body) {
        if (agentPosition == null || targetPosition == null || body == null) {
            return targetPosition;
        }
        int left = body.x;
        int right = body.x + body.width;
        if (agentPosition.x > left && agentPosition.x < right) {
            // inside the body: keep the middle, so the retreat still has a side to leave by
            return targetPosition;
        }
        return new Point(agentPosition.x <= left ? left : right, targetPosition.y);
    }

    static boolean held(Monster target) {
        return target.isBuffed(MonsterStatus.STUN) || target.isBuffed(MonsterStatus.FREEZE)
                || target.isBuffed(MonsterStatus.SHADOW_WEB);
    }
}
