package server.agents.capabilities.navigation;

import client.Character;
import client.Skill;
import constants.skills.FPWizard;
import constants.skills.Hermit;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import scripting.event.EventInstanceManager;
import server.StatEffect;
import server.agents.capabilities.movement.AgentMovementSkillStateRuntime;
import server.agents.runtime.AgentRuntimeEntry;
import server.maps.MapleMap;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** A training Agent may hop with Teleport or Flash Jump; party-quest maps and event instances keep their own rules. */
class AgentTrainingFieldHopPolicyTest {
    private static final int HENESYS_HUNTING_GROUND = 104040000;
    private static final int RJPQ_DARK_LAB_TWO = 926100202;

    @Test
    void aMageHopsOnAnOrdinaryFieldButNotInAnEventOrAPartyQuestRoom() {
        try (MockedStatic<client.SkillFactory> skills = skillCosting(FPWizard.TELEPORT, 13)) {
            Character training = agent(HENESYS_HUNTING_GROUND, null, FPWizard.TELEPORT, 1_000);
            AgentRuntimeEntry entry = new AgentRuntimeEntry(training, null, null);
            assertTrue(AgentMovementSkillPolicy.canHopOnTrainingField(entry, training,
                    AgentNavigationGraph.EdgeType.TELEPORT, 1_000L));

            Character inEvent = agent(HENESYS_HUNTING_GROUND, mock(EventInstanceManager.class), FPWizard.TELEPORT, 1_000);
            assertFalse(AgentMovementSkillPolicy.canHopOnTrainingField(new AgentRuntimeEntry(inEvent, null, null),
                    inEvent, AgentNavigationGraph.EdgeType.TELEPORT, 1_000L));

            Character strayInLab = agent(RJPQ_DARK_LAB_TWO, null, FPWizard.TELEPORT, 1_000);
            assertFalse(AgentMovementSkillPolicy.canHopOnTrainingField(new AgentRuntimeEntry(strayInLab, null, null),
                    strayInLab, AgentNavigationGraph.EdgeType.TELEPORT, 1_000L));
        }
    }

    @Test
    void aHopKeepsTheMpReserveAndTheSharedCooldown() {
        try (MockedStatic<client.SkillFactory> skills = skillCosting(Hermit.FLASH_JUMP, 13)) {
            Character drained = agent(HENESYS_HUNTING_GROUND, null, Hermit.FLASH_JUMP, 400);   // reserve is 40 % of 1,000
            assertFalse(AgentMovementSkillPolicy.canHopOnTrainingField(new AgentRuntimeEntry(drained, null, null),
                    drained, AgentNavigationGraph.EdgeType.FLASH_JUMP, 1_000L));

            Character thief = agent(HENESYS_HUNTING_GROUND, null, Hermit.FLASH_JUMP, 1_000);
            AgentRuntimeEntry entry = new AgentRuntimeEntry(thief, null, null);
            assertTrue(AgentMovementSkillPolicy.canHopOnTrainingField(entry, thief,
                    AgentNavigationGraph.EdgeType.FLASH_JUMP, 1_000L));
            AgentMovementSkillStateRuntime.recordCast(entry, 1_000L);
            assertFalse(AgentMovementSkillPolicy.canHopOnTrainingField(entry, thief,
                    AgentNavigationGraph.EdgeType.FLASH_JUMP, 1_100L));
        }
    }

    @Test
    void anAgentWithoutTheSkillNeverHops() {
        Character warrior = agent(HENESYS_HUNTING_GROUND, null, 0, 1_000);
        assertFalse(AgentMovementSkillPolicy.canHopOnTrainingField(new AgentRuntimeEntry(warrior, null, null),
                warrior, AgentNavigationGraph.EdgeType.TELEPORT, 1_000L));
    }

    @Test
    void onlyAMasteredSkillCrossesBetweenPlatformsAndNeverOnPartyQuestGround() {
        try (MockedStatic<client.SkillFactory> skills = skillCosting(FPWizard.TELEPORT, 13)) {
            AgentNavigationGraph.Edge link = new AgentNavigationGraph.Edge(1, 2, AgentNavigationGraph.EdgeType.TELEPORT,
                    new java.awt.Point(0, 100), new java.awt.Point(150, 40), 0, 0, 0, 0, 0, 150);
            Character master = agent(HENESYS_HUNTING_GROUND, null, FPWizard.TELEPORT, 1_000);
            assertTrue(AgentMovementSkillPolicy.canUseActivePath(master, link));

            Character novice = agent(HENESYS_HUNTING_GROUND, null, FPWizard.TELEPORT, 1_000);
            when(novice.getSkillLevel(FPWizard.TELEPORT)).thenReturn(19);
            assertFalse(AgentMovementSkillPolicy.canUseActivePath(novice, link), "the link is laid out for the mastered range");

            Character inEvent = agent(HENESYS_HUNTING_GROUND, mock(EventInstanceManager.class), FPWizard.TELEPORT, 1_000);
            assertFalse(AgentMovementSkillPolicy.canUseActivePath(inEvent, link));

            Character strayInLab = agent(RJPQ_DARK_LAB_TWO, null, FPWizard.TELEPORT, 1_000);
            assertFalse(AgentMovementSkillPolicy.canUseActivePath(strayInLab, link));

            assertTrue(AgentMovementSkillPolicy.authorsTrainingLinks(HENESYS_HUNTING_GROUND));
            assertFalse(AgentMovementSkillPolicy.authorsTrainingLinks(RJPQ_DARK_LAB_TWO));
        }
    }

    @Test
    void flashJumpHopCarriesWhatAPlayersDoesAtEachLevel() {
        // a player's jump with Flash Jump pressed at the top, launch to landing on flat ground, from the client's
        // own movement packets: about 180 px at level 1, 227 px at level 10, 311 px at level 20
        server.maps.MapleMap map = AgentNavigationMapLoader.loadMapGeometry(910000022);
        java.awt.Point from = new java.awt.Point(900, 94);
        int[][] expected = {{1, 180}, {10, 227}, {20, 311}, {30, 311}};
        for (int[] row : expected) {
            java.awt.Point landing = AgentNavigationGraphService.flashJumpLandingPoint(map, from, -1,
                    new server.agents.capabilities.movement.AgentMovementProfile(100, 100),
                    server.agents.capabilities.movement.AgentMovementSkillConfig.flashJumpReach(row[0]),
                    server.agents.capabilities.movement.AgentMovementSkillConfig.flashJumpLift(row[0]));
            org.junit.jupiter.api.Assertions.assertNotNull(landing);
            org.junit.jupiter.api.Assertions.assertEquals(row[1], from.x - landing.x, 15.0, "level " + row[0]);
        }
    }

    @Test
    void flashJumpImpulseSharesAreTheClientsAtTheMeasuredLevels() {
        org.junit.jupiter.api.Assertions.assertEquals(350.0 / 550.0,
                server.agents.capabilities.movement.AgentMovementSkillConfig.flashJumpReach(1), 1e-9);
        org.junit.jupiter.api.Assertions.assertEquals(430.0 / 550.0,
                server.agents.capabilities.movement.AgentMovementSkillConfig.flashJumpReach(10), 1e-9);
        org.junit.jupiter.api.Assertions.assertEquals(1.0,
                server.agents.capabilities.movement.AgentMovementSkillConfig.flashJumpReach(20), 1e-9);
        org.junit.jupiter.api.Assertions.assertEquals(250.0 / 350.0,
                server.agents.capabilities.movement.AgentMovementSkillConfig.flashJumpLift(1), 1e-9);
        org.junit.jupiter.api.Assertions.assertEquals(290.0 / 350.0,
                server.agents.capabilities.movement.AgentMovementSkillConfig.flashJumpLift(10), 1e-9);
        org.junit.jupiter.api.Assertions.assertEquals(1.0,
                server.agents.capabilities.movement.AgentMovementSkillConfig.flashJumpLift(20), 1e-9);
    }

    private static MockedStatic<client.SkillFactory> skillCosting(int skillId, int mp) {
        Skill skill = mock(Skill.class);
        StatEffect effect = mock(StatEffect.class);
        when(skill.getEffect(anyInt())).thenReturn(effect);
        when(effect.getMpCon()).thenReturn((short) mp);
        MockedStatic<client.SkillFactory> skills = mockStatic(client.SkillFactory.class);
        skills.when(() -> client.SkillFactory.getSkill(skillId)).thenReturn(skill);
        return skills;
    }

    private static Character agent(int mapId, EventInstanceManager event, int skillId, int mp) {
        MapleMap map = mock(MapleMap.class);
        when(map.getId()).thenReturn(mapId);
        Character agent = mock(Character.class);
        when(agent.getMapId()).thenReturn(mapId);
        when(agent.getMap()).thenReturn(map);
        when(agent.getEventInstance()).thenReturn(event);
        if (skillId != 0) {
            when(agent.getSkillLevel(skillId)).thenReturn(20);
        }
        when(agent.getMaxMp()).thenReturn(1_000);
        when(agent.getMp()).thenReturn(mp);
        return agent;
    }
}
