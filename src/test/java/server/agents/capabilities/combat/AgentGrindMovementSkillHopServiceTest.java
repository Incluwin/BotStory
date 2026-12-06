package server.agents.capabilities.combat;

import client.Character;
import client.Skill;
import constants.skills.FPWizard;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import server.StatEffect;
import server.agents.runtime.AgentRuntimeEntry;
import server.maps.Foothold;
import server.maps.FootholdTree;
import server.maps.MapleMap;

import java.awt.Point;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AgentGrindMovementSkillHopServiceTest {
    @Test
    void aMageTeleportsTowardAFarWalkTargetOnItsPlatformAndPaysTheMp() {
        try (MockedStatic<client.SkillFactory> skills = teleportCosting(13)) {
            Character mage = mage(new Point(0, 100));
            AgentRuntimeEntry entry = new AgentRuntimeEntry(mage, null, null);

            assertTrue(AgentGrindMovementSkillHopService.tryHop(entry, mage, new Point(0, 100), new Point(400, 100)));

            verify(mage).applyHpMpChange(0, 0, -13);
            verify(mage).setPosition(new Point(150, 100));
        }
    }

    @Test
    void aShortWalkAnotherHeightOrACooldownIsNotAHop() {
        try (MockedStatic<client.SkillFactory> skills = teleportCosting(13)) {
            Character mage = mage(new Point(0, 100));
            AgentRuntimeEntry entry = new AgentRuntimeEntry(mage, null, null);

            assertFalse(AgentGrindMovementSkillHopService.tryHop(entry, mage, new Point(0, 100), new Point(120, 100)),
                    "a hop would overshoot");
            assertFalse(AgentGrindMovementSkillHopService.tryHop(entry, mage, new Point(0, 100), new Point(400, -200)),
                    "the target is on another level");
            verify(mage, never()).applyHpMpChange(anyInt(), anyInt(), anyInt());

            assertTrue(AgentGrindMovementSkillHopService.tryHop(entry, mage, new Point(0, 100), new Point(400, 100)));
            assertFalse(AgentGrindMovementSkillHopService.tryHop(entry, mage, new Point(150, 100), new Point(400, 100)),
                    "the shared cast cooldown has not passed");
        }
    }

    private static MockedStatic<client.SkillFactory> teleportCosting(int mp) {
        Skill skill = mock(Skill.class);
        StatEffect effect = mock(StatEffect.class);
        when(skill.getEffect(anyInt())).thenReturn(effect);
        when(effect.getMpCon()).thenReturn((short) mp);
        MockedStatic<client.SkillFactory> skills = mockStatic(client.SkillFactory.class);
        skills.when(() -> client.SkillFactory.getSkill(FPWizard.TELEPORT)).thenReturn(skill);
        return skills;
    }

    private static Character mage(Point position) {
        FootholdTree tree = new FootholdTree(new Point(-1000, -1000), new Point(1000, 1000));
        tree.insert(new Foothold(new Point(-500, 100), new Point(800, 100), 1));
        MapleMap map = mock(MapleMap.class);
        when(map.getFootholds()).thenReturn(tree);
        when(map.getId()).thenReturn(104040000);
        Character mage = mock(Character.class);
        when(mage.getMap()).thenReturn(map);
        when(mage.getMapId()).thenReturn(104040000);
        when(mage.getPosition()).thenReturn(position);
        when(mage.getSkillLevel(FPWizard.TELEPORT)).thenReturn(20);
        when(mage.getMaxMp()).thenReturn(1_000);
        when(mage.getMp()).thenReturn(1_000);
        when(mage.applyHpMpChange(anyInt(), anyInt(), anyInt())).thenReturn(true);
        return mage;
    }
}
