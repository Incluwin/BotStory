package server.agents.capabilities.combat;

import client.Skill;
import constants.skills.Bowmaster;
import constants.skills.Corsair;
import constants.skills.Marksman;
import constants.skills.WindArcher;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AgentHeldShotTimingTest {
    @Test
    void hurricaneAndRapidFireAreHeldShots() {
        assertTrue(AgentAttackExecutionProvider.isHeldShotSkill(Bowmaster.HURRICANE));
        assertTrue(AgentAttackExecutionProvider.isHeldShotSkill(WindArcher.HURRICANE));
        assertTrue(AgentAttackExecutionProvider.isHeldShotSkill(Corsair.RAPID_FIRE));
        assertFalse(AgentAttackExecutionProvider.isHeldShotSkill(Marksman.PIERCING_ARROW)); // a real charge
        assertFalse(AgentAttackExecutionProvider.isHeldShotSkill(0));
    }

    @Test
    void aHeldShotFiresAtTheClientsIntervalWhateverTheSwingOrTheKeydownChargeTakes() {
        Skill hurricane = mock(Skill.class);
        when(hurricane.getId()).thenReturn(Bowmaster.HURRICANE);
        when(hurricane.getKeydownTime()).thenReturn(420);

        AgentAttackExecutionProvider.SkillAttackTiming timing =
                AgentAttackExecutionProvider.resolveSkillAttackTiming(hurricane, "shoot1", null, null);

        assertEquals(120, timing.cooldownMs());
        assertEquals(60, timing.hitDelayMs());
    }
}
