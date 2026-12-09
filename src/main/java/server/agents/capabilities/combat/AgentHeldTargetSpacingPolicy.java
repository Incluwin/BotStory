package server.agents.capabilities.combat;

import client.Character;
import client.status.MonsterStatus;
import server.agents.capabilities.combat.data.AgentMobHitboxProvider;
import server.life.Monster;

import java.awt.Point;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;

/**
 * Where a ranged or magic Agent measures its spacing from when a monster beside it is stunned, frozen or webbed.
 *
 * <p>Spacing is measured from a monster's position, which is the middle of its body. A held monster still hurts
 * on contact and no longer walks away, so an Agent standing 80 px from the middle of a body 67 px wide either
 * side kept being hit by the monster it had just frozen (live trials 2026-12-09: 38 of a mage's 80 hits under
 * Cold Beam came from a frozen monster). For a held monster the spacing point is the edge of its body nearest
 * the Agent, so the existing retreat band and retreat step keep the Agent clear of the body itself. A player
 * steps back from what they froze; a monster that is still walking is left to the ordinary spacing.</p>
 *
 * <p>The target is not the only held monster: Ice Strike freezes six at once and Cold Beam leaves earlier targets
 * frozen behind the Agent (after the first cut, 21 of 29 hits under Ice Strike still came from frozen monsters).
 * So a held monster whose body is inside the retreat band, and nearer than the target's own spacing point, is
 * the one to step away from; the Agent keeps attacking its target meanwhile.</p>
 */
public final class AgentHeldTargetSpacingPolicy {
    public static final boolean ENABLED = config.AgentTuning.booleanValue(
            "server.agents.capabilities.combat.AgentHeldTargetSpacingPolicy.ENABLED");

    private AgentHeldTargetSpacingPolicy() {
    }

    /** A held monster as spacing sees it: where it stands and the body it occupies. */
    record HeldBody(Point position, Rectangle body) {
    }

    /** {@code targetPosition}, or the point to keep clear of when a held monster (the target or another) is close. */
    public static Point spacingPosition(Character agent, Point agentPosition, Monster target, Point targetPosition) {
        if (!ENABLED || agent == null || agentPosition == null || targetPosition == null) {
            return targetPosition;
        }
        AgentMobHitboxProvider hitboxes = AgentMobHitboxProvider.getInstance();
        Point ownPoint = target != null && held(target)
                ? spacingPosition(agentPosition, targetPosition, hitboxes.getMobBounds(target))
                : targetPosition;
        List<HeldBody> others = new ArrayList<>();
        for (Monster mob : server.agents.perception.AgentMapPerception.monsters(agent.getMap())) {
            if (mob != target && AgentCombatTargetEligibilityPolicy.isHostileLivingMonster(mob) && held(mob)) {
                others.add(new HeldBody(mob.getPosition(), hitboxes.getMobBounds(mob)));
            }
        }
        return nearest(agentPosition, ownPoint, others,
                AgentCombatConfig.cfg.RANGED_RETREAT_THRESHOLD_X, AgentCombatConfig.cfg.RANGED_DEGENERATE_RANGE_Y);
    }

    /**
     * {@code ownPoint} unless one of {@code others} has its body inside the band and nearer than {@code ownPoint};
     * then that body's spacing point.
     */
    static Point nearest(Point agentPosition, Point ownPoint, List<HeldBody> others, int bandX, int bandY) {
        Point best = ownPoint;
        int bestGap = Math.abs(ownPoint.x - agentPosition.x);
        for (HeldBody other : others) {
            if (other.position() == null || other.body() == null
                    || Math.abs(other.position().y - agentPosition.y) > bandY) {
                continue;
            }
            Point point = spacingPosition(agentPosition, other.position(), other.body());
            int gap = gap(agentPosition, other.body());
            if (gap <= bandX && gap < bestGap) {
                best = point;
                bestGap = gap;
            }
        }
        return best;
    }

    /** Horizontal distance from the Agent to the body; 0 inside it. */
    static int gap(Point agentPosition, Rectangle body) {
        int left = body.x;
        int right = body.x + body.width;
        return agentPosition.x < left ? left - agentPosition.x : agentPosition.x > right ? agentPosition.x - right : 0;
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
