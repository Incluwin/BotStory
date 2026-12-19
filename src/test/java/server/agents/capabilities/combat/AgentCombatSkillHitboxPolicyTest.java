package server.agents.capabilities.combat;

import client.Character;
import constants.skills.Crossbowman;
import constants.skills.Hermit;
import constants.skills.Hunter;
import org.junit.jupiter.api.Test;
import server.StatEffect;

import java.awt.Point;
import java.awt.Rectangle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AgentCombatSkillHitboxPolicyTest {
    @Test
    void identifiesStrikePointAnchoredAoeSkills() {
        assertTrue(AgentCombatSkillHitboxPolicy.isStrikePointAnchoredAoeSkill(Hunter.ARROW_BOMB));
        assertFalse(AgentCombatSkillHitboxPolicy.isStrikePointAnchoredAoeSkill(Crossbowman.IRON_ARROW));
    }

    @Test
    void preservesCloseRangeFallbackGeometry() {
        Character agent = mock(Character.class);
        when(agent.getPosition()).thenReturn(new Point(100, 200));
        StatEffect effect = mock(StatEffect.class);
        when(effect.getRange()).thenReturn(130);

        Rectangle hitBox = AgentCombatSkillHitboxPolicy.fallbackCloseRangeSkillHitBox(effect, agent, null, false);

        assertEquals(new Rectangle(100, 150, 130, 70), hitBox);
    }

    @Test
    void preservesDefaultCloseRangeFallbackGeometry() {
        Character agent = mock(Character.class);
        when(agent.getPosition()).thenReturn(new Point(100, 200));
        StatEffect effect = mock(StatEffect.class);
        when(effect.getRange()).thenReturn(0);

        Rectangle hitBox = AgentCombatSkillHitboxPolicy.fallbackCloseRangeSkillHitBox(effect, agent, null, false);

        assertEquals(new Rectangle(100, 150, 80, 70), hitBox);
    }

    @Test
    void preservesLeftFacingCloseRangeFallbackGeometry() {
        Character agent = mock(Character.class);
        when(agent.getPosition()).thenReturn(new Point(100, 200));
        StatEffect effect = mock(StatEffect.class);
        when(effect.getRange()).thenReturn(130);

        Rectangle hitBox = AgentCombatSkillHitboxPolicy.fallbackCloseRangeSkillHitBox(effect, agent, null, true);

        assertEquals(new Rectangle(-30, 150, 130, 70), hitBox);
    }

    @Test
    void preservesProjectileFallbackGeometryForRangedAndMagicRoutes() {
        Character agent = mock(Character.class);
        when(agent.getPosition()).thenReturn(new Point(100, 200));
        when(agent.getSkills()).thenReturn(java.util.Map.of());
        StatEffect effect = mock(StatEffect.class);
        when(effect.getRange()).thenReturn(0);

        Rectangle ranged = AgentCombatSkillHitboxPolicy.fallbackSkillHitBox(
                effect, agent, false, AgentAttackRoute.RANGED, 0, null);
        Rectangle magicLeft = AgentCombatSkillHitboxPolicy.fallbackSkillHitBox(
                effect, agent, true, AgentAttackRoute.MAGIC, 0, null);

        assertEquals(new Rectangle(105, 150, 395, 100), ranged);
        assertEquals(new Rectangle(-300, 150, 395, 100), magicLeft);
    }

    @Test
    void preservesProjectileFallbackRangeScaling() {
        Character agent = mock(Character.class);
        when(agent.getPosition()).thenReturn(new Point(100, 200));
        when(agent.getSkills()).thenReturn(java.util.Map.of());
        StatEffect effect = mock(StatEffect.class);
        when(effect.getRange()).thenReturn(150);

        Rectangle hitBox = AgentCombatSkillHitboxPolicy.fallbackSkillHitBox(
                effect, agent, false, AgentAttackRoute.MAGIC, 0, null);

        assertEquals(new Rectangle(105, 150, 145, 100), hitBox);
    }

    @Test
    void treatsWzProjectileRangeAsAbsolutePixels() {
        Character agent = mock(Character.class);
        when(agent.getPosition()).thenReturn(new Point(100, 200));
        when(agent.getSkills()).thenReturn(java.util.Map.of());
        StatEffect effect = mock(StatEffect.class);
        when(effect.getRange()).thenReturn(215);

        Rectangle hitBox = AgentCombatSkillHitboxPolicy.fallbackSkillHitBox(
                effect, agent, false, AgentAttackRoute.RANGED, 0, null);

        assertEquals(new Rectangle(105, 150, 210, 100), hitBox);
    }

    @Test
    void usesMeasuredPierceLineProjectileReach() {
        Character agent = mock(Character.class);
        when(agent.getPosition()).thenReturn(new Point(100, 200));
        when(agent.getSkills()).thenReturn(java.util.Map.of());
        StatEffect effect = mock(StatEffect.class);
        when(effect.getRange()).thenReturn(100);

        Rectangle ironArrow = AgentCombatSkillHitboxPolicy.fallbackSkillHitBox(
                effect, agent, false, AgentAttackRoute.RANGED, Crossbowman.IRON_ARROW, null);
        Rectangle avenger = AgentCombatSkillHitboxPolicy.fallbackSkillHitBox(
                effect, agent, false, AgentAttackRoute.RANGED, Hermit.AVENGER, null);

        assertEquals(new Rectangle(105, 168, 95, 4), ironArrow);
        assertEquals(new Rectangle(105, 140, 95, 60), avenger);
    }

    @Test
    void bigBangCoversBothSidesOfTheCasterAsMeasuredInTheClient() {
        Character agent = mock(Character.class);
        when(agent.getPosition()).thenReturn(new Point(100, 200));
        when(agent.getSkills()).thenReturn(java.util.Map.of());
        StatEffect effect = mock(StatEffect.class);
        when(effect.getRange()).thenReturn(0);

        for (int bigBang : new int[]{constants.skills.FPArchMage.BIG_BANG, constants.skills.ILArchMage.BIG_BANG,
                constants.skills.Bishop.BIG_BANG}) {
            Rectangle right = AgentCombatSkillHitboxPolicy.fallbackSkillHitBox(
                    effect, agent, false, AgentAttackRoute.MAGIC, bigBang, null);
            Rectangle left = AgentCombatSkillHitboxPolicy.fallbackSkillHitBox(
                    effect, agent, true, AgentAttackRoute.MAGIC, bigBang, null);

            assertEquals(new Rectangle(10, 150, 180, 100), right);
            assertEquals(right, left, "facing does not move a burst around the caster");
            // the client hit a 46 px wide target centred 105 px away on either side and missed it at 125 px
            assertTrue(right.intersects(new Rectangle(100 + 105 - 23, 150, 46, 30)));
            assertTrue(right.intersects(new Rectangle(100 - 105 - 23, 150, 46, 30)));
            assertFalse(right.intersects(new Rectangle(100 + 125 - 23, 150, 46, 30)));
            assertFalse(right.intersects(new Rectangle(100 - 125 - 23, 150, 46, 30)));
        }
    }
}
