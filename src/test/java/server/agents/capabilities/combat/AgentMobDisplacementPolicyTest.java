package server.agents.capabilities.combat;

import constants.skills.Bowmaster;
import constants.skills.Brawler;
import constants.skills.Buccaneer;
import constants.skills.ChiefBandit;
import constants.skills.Hero;
import constants.skills.Hunter;
import constants.skills.WindArcher;
import org.junit.jupiter.api.Test;
import server.StatEffect;

import java.awt.Point;
import java.awt.Rectangle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The landing spots measured in the client on 2026-12-06 (tools/balance/SERVER_FACTS.md). */
class AgentMobDisplacementPolicyTest {
    private static StatEffect boxed(Rectangle facingLeft) {
        StatEffect effect = mock(StatEffect.class);
        when(effect.hasBoundingBox()).thenReturn(true);
        when(effect.calculateBoundingBox(any(Point.class), anyBoolean())).thenReturn(facingLeft);
        return effect;
    }

    @Test
    void aDashLandsEverythingItHitsOnOneSpotBeyondItsEnd() {
        StatEffect rush = boxed(new Rectangle(-170, -50, 170, 50));
        // caster at 1000 facing left: wherever the monster stood, it lands 170 + 200 px to the left
        assertEquals(630, AgentMobDisplacementPolicy.landingX(Hero.RUSH, rush, 1000, -1, -1, 990, 0.0));
        assertEquals(630, AgentMobDisplacementPolicy.landingX(Hero.RUSH, rush, 1000, -1, -1, 850, 0.0));
        assertEquals(1370, AgentMobDisplacementPolicy.landingX(Hero.RUSH, rush, 1000, 1, 1, 1100, 0.0));
    }

    @Test
    void aWideMonsterStandingSlightlyBehindTheCasterIsStillThrownForward() {
        StatEffect rush = boxed(new Rectangle(-170, -50, 170, 50));
        // facing right (+1) with the monster's centre 10 px behind (towardMob -1): forward, not 370 px backwards
        assertEquals(1370, AgentMobDisplacementPolicy.landingX(Hero.RUSH, rush, 1000, -1, 1, 990, 0.0));
    }

    @Test
    void assaulterMovesOnlyTheCharacter() {
        assertNull(AgentMobDisplacementPolicy.landingX(ChiefBandit.ASSAULTER,
                boxed(new Rectangle(-200, -50, 200, 50)), 1000, -1, -1, 900, 0.0));
    }

    @Test
    void backspinBlowThrowsWhatItHitsBehindTheCaster() {
        // what Backspin Blow hits stands behind the caster, so "toward the monster" is the backward direction
        assertEquals(1190, AgentMobDisplacementPolicy.landingX(Brawler.BACK_SPIN_BLOW,
                boxed(new Rectangle(0, -50, 140, 50)), 1000, 1, -1, 1050, 0.0));
    }

    @Test
    void dragonsBreathThrowsToAFixedDistanceFromTheCaster() {
        assertEquals(610, AgentMobDisplacementPolicy.landingX(Bowmaster.DRAGONS_BREATH, mock(StatEffect.class), 1000, -1, -1, 980, 0.0));
    }

    @Test
    void powerKnockBackPushesOnItsOwnChance() {
        StatEffect effect = mock(StatEffect.class);
        when(effect.getProp()).thenReturn(0.7);
        assertEquals(775, AgentMobDisplacementPolicy.landingX(Hunter.POWER_KNOCKBACK, effect, 1000, -1, -1, 900, 0.69));
        assertNull(AgentMobDisplacementPolicy.landingX(Hunter.POWER_KNOCKBACK, effect, 1000, -1, -1, 900, 0.71));
    }

    @Test
    void stormBreakPushesItsOwnDistance() {
        StatEffect effect = mock(StatEffect.class);
        when(effect.getProp()).thenReturn(1.0);
        when(effect.getX()).thenReturn(300);
        assertEquals(1400, AgentMobDisplacementPolicy.landingX(WindArcher.STORM_BREAK, effect, 1000, 1, 1, 1100, 0.5));
    }

    @Test
    void monsterMagnetGathersJustPastTheCaster() {
        // monsters 155 and 245 px to the left both land 80 px to the right of the caster
        assertEquals(1080, AgentMobDisplacementPolicy.landingX(Hero.MONSTER_MAGNET, mock(StatEffect.class), 1000, -1, -1, 845, 0.0));
        assertEquals(1080, AgentMobDisplacementPolicy.landingX(Hero.MONSTER_MAGNET, mock(StatEffect.class), 1000, -1, -1, 755, 0.0));
    }

    @Test
    void snatchPullsToTheCastersFront() {
        assertEquals(960, AgentMobDisplacementPolicy.landingX(Buccaneer.SNATCH, mock(StatEffect.class), 1000, -1, -1, 700, 0.0));
    }

    @Test
    void anOrdinaryAttackMovesNothing() {
        assertNull(AgentMobDisplacementPolicy.landingX(Hero.BRANDISH, mock(StatEffect.class), 1000, -1, -1, 900, 0.0));
    }
}
