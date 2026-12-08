package server.agents.diagnostics.arena;

import client.Job;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArenaOptionsTest {
    @Test
    void defaultsRunEveryScenarioWithTheProfileBuild() {
        ArenaOptions options = ArenaOptions.parse(new String[]{"ProbeHero"});
        assertEquals("ProbeHero", options.agentName());
        assertEquals(ArenaOptions.ALL_SCENARIOS, options.scenarios());
        assertTrue(options.profileBuild());
        assertFalse(options.wantsShaping());
        assertTrue(options.confirmSeconds() >= options.roundOneSeconds());
    }

    @Test
    void parsesJobScenarioAndBuild() {
        ArenaOptions options = ArenaOptions.parse(new String[]{"a", "job=hero", "scenario=boss,single", "build=max", "seconds=8", "long=20", "pack=4"});
        assertEquals(Job.HERO, options.job());
        assertEquals(120, options.level());
        assertEquals(List.of("boss", "single"), options.scenarios());
        assertFalse(options.profileBuild());
        assertEquals(8, options.roundOneSeconds());
        assertEquals(20, options.confirmSeconds());
        assertEquals(4, options.packSize());
        assertTrue(options.wantsShaping());
    }

    @Test
    void parsesLearningOptions() {
        assertFalse(ArenaOptions.parse(new String[]{"a"}).learn());
        ArenaOptions learn = ArenaOptions.parse(new String[]{"a", "policy=learn"});
        assertTrue(learn.learn());
        assertFalse(learn.relaxPriors());
        assertTrue(learn.learnSeconds() >= 60);
        ArenaOptions relaxed = ArenaOptions.parse(new String[]{"a", "learn=240", "priors=off"});
        assertTrue(relaxed.learn());
        assertEquals(240, relaxed.learnSeconds());
        assertTrue(relaxed.relaxPriors());
        assertThrows(IllegalArgumentException.class, () -> ArenaOptions.parse(new String[]{"a", "priors=off"}));
        assertThrows(IllegalArgumentException.class, () -> ArenaOptions.parse(new String[]{"a", "learn=30"}));
        assertThrows(IllegalArgumentException.class, () -> ArenaOptions.parse(new String[]{"a", "policy=guess"}));
    }

    @Test
    void rejectsBadInput() {
        assertThrows(IllegalArgumentException.class, () -> ArenaOptions.parse(new String[0]));
        assertThrows(IllegalArgumentException.class, () -> ArenaOptions.parse(new String[]{"a", "scenario=raid"}));
        assertThrows(IllegalArgumentException.class, () -> ArenaOptions.parse(new String[]{"a", "seconds=30", "long=10"}));
        assertThrows(IllegalArgumentException.class, () -> ArenaOptions.parse(new String[]{"a", "pack=1"}));
        assertThrows(IllegalArgumentException.class, () -> ArenaOptions.parse(new String[]{"a", "bogus"}));
    }

    @Test
    void survivalIsOnlyRunWhenNamedAndCarriesTheSkillsToFightWithout() {
        assertFalse(ArenaOptions.parse(new String[]{"a"}).scenarios().contains(ArenaOptions.SURVIVAL));
        assertFalse(ArenaOptions.parse(new String[]{"a", "scenario=all"}).scenarios().contains(ArenaOptions.SURVIVAL));
        ArenaOptions options = ArenaOptions.parse(new String[]{"a", "scenario=survival", "without=2201003,2211002"});
        assertEquals(java.util.List.of(ArenaOptions.SURVIVAL), options.scenarios());
        assertEquals(java.util.List.of(2201003, 2211002), options.without());
        org.junit.jupiter.api.Assertions.assertTrue(options.survivalOnly());
        assertFalse(ArenaOptions.parse(new String[]{"a", "scenario=single,survival"}).survivalOnly());
    }

    @Test
    void forcingASkillIsOnlyForSurvivalRuns() {
        assertEquals(2201004, ArenaOptions.parse(new String[]{"a", "scenario=survival", "force=2201004"}).forceSkillId());
        assertEquals(0, ArenaOptions.parse(new String[]{"a", "scenario=survival"}).forceSkillId());
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> ArenaOptions.parse(new String[]{"a", "scenario=single", "force=2201004"}));
    }
}
