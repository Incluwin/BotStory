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

    private static AgentHeldTargetSpacingPolicy.HeldBody heldAt(int x) {
        return new AgentHeldTargetSpacingPolicy.HeldBody(new Point(x, 0), new Rectangle(x - 68, -128, 134, 106));
    }

    @Test
    void aHeldMonsterBesideTheAgentOutranksAFartherTarget() {
        Point agent = new Point(0, 0);
        Point target = new Point(400, 0);
        // a frozen monster 100 px behind the Agent: its body's near edge is 34 px away, inside the 80 px band
        Point chosen = AgentHeldTargetSpacingPolicy.nearest(agent, target, java.util.List.of(heldAt(-100)), 80, 60);
        assertEquals(new Point(-34, 0), chosen);
    }

    @Test
    void aHeldMonsterOutsideTheBandOrOnAnotherLevelIsIgnored() {
        Point agent = new Point(0, 0);
        Point target = new Point(400, 0);
        assertSame(target, AgentHeldTargetSpacingPolicy.nearest(agent, target, java.util.List.of(heldAt(-300)), 80, 60));
        AgentHeldTargetSpacingPolicy.HeldBody above = new AgentHeldTargetSpacingPolicy.HeldBody(
                new Point(-100, -200), new Rectangle(-168, -328, 134, 106));
        assertSame(target, AgentHeldTargetSpacingPolicy.nearest(agent, target, java.util.List.of(above), 80, 60));
    }

    @Test
    void theTargetsOwnEdgeWinsWhenItIsTheNearest() {
        Point agent = new Point(0, 0);
        Point ownEdge = new Point(20, 0);
        assertSame(ownEdge, AgentHeldTargetSpacingPolicy.nearest(agent, ownEdge, java.util.List.of(heldAt(-100)), 80, 60));
    }

    @Test
    void anAgentInsideAnotherHeldBodyRetreatsFromThatBodysMiddle() {
        Point agent = new Point(0, 0);
        Point target = new Point(400, 0);
        assertEquals(new Point(-30, 0),
                AgentHeldTargetSpacingPolicy.nearest(agent, target, java.util.List.of(heldAt(-30)), 80, 60));
    }
}
