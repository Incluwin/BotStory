package server.agents.capabilities.combat;

import client.status.MonsterStatus;
import org.junit.jupiter.api.Test;
import server.life.Monster;

import java.awt.Point;
import java.awt.Rectangle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AgentHeldTargetSpacingPolicyTest {
    private static final Rectangle BODY = new Rectangle(-68, -128, 134, 106);  // a Dark Wyvern standing at x 0

    @Test
    void spacingIsMeasuredFromTheNearEdgeOfAHeldBody() {
        Point target = new Point(0, 0);
        assertEquals(new Point(66, 0), AgentHeldTargetSpacingPolicy.spacingPosition(new Point(150, 0), target, BODY));
        assertEquals(new Point(-68, 0), AgentHeldTargetSpacingPolicy.spacingPosition(new Point(-150, 0), target, BODY));
    }

    @Test
    void anAgentInsideTheBodyStillRetreatsFromItsMiddle() {
        Point target = new Point(0, 0);
        assertSame(target, AgentHeldTargetSpacingPolicy.spacingPosition(new Point(30, 0), target, BODY));
    }

    @Test
    void aTargetWithNoKnownBodyKeepsItsOwnPosition() {
        Point target = new Point(0, 0);
        assertSame(target, AgentHeldTargetSpacingPolicy.spacingPosition(new Point(150, 0), target, null));
    }

    @Test
    void onlyStunFreezeAndWebCountAsHeld() {
        Monster walking = mock(Monster.class);
        assertFalse(AgentHeldTargetSpacingPolicy.held(walking));
        for (MonsterStatus status : new MonsterStatus[]{MonsterStatus.STUN, MonsterStatus.FREEZE, MonsterStatus.SHADOW_WEB}) {
            Monster held = mock(Monster.class);
            when(held.isBuffed(status)).thenReturn(true);
            assertTrue(AgentHeldTargetSpacingPolicy.held(held), status.name());
        }
        Monster slowed = mock(Monster.class);
        when(slowed.isBuffed(MonsterStatus.SPEED)).thenReturn(true);
        assertFalse(AgentHeldTargetSpacingPolicy.held(slowed));
    }

    @Test
    void aWalkingTargetKeepsItsOwnPosition() {
        Point target = new Point(0, 0);
        assertSame(target, AgentHeldTargetSpacingPolicy.spacingPosition(new Point(150, 0), mock(Monster.class), target));
    }
}
