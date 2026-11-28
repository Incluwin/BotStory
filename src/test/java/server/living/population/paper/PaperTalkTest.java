package server.living.population.paper;

import client.Character;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import server.living.population.CitizenSession;
import config.PopulationConfig;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/** Town talk about the paper on its first day (docs/WORLD_SYSTEMS_PLAN.md N1.3; live check N1-P4). */
class PaperTalkTest {
    private static final int WEEK = (int) LocalDate.of(2026, 11, 16).toEpochDay();
    private static final int HENESYS = 100000000;
    private static final int FIELD = 100010000;
    private static final long MINUTE = 60_000L;
    private static final long ISSUED = LocalDateTime.of(2026, 11, 22, 0, 0).toInstant(ZoneOffset.UTC).toEpochMilli();

    private final PaperFakes.Store store = new PaperFakes.Store();
    private final PopulationConfig config = new PopulationConfig();
    private final List<Character> onMap = new ArrayList<>(List.of(mock(Character.class)));
    private final CitizenSession session = mock(CitizenSession.class);
    private boolean heard = true;
    private int spoken;
    private PaperTalk talk;

    @BeforeEach
    void setUp() {
        config.PAPER_ENABLED = true;
        session.mapId = HENESYS;
        keep("Quillabee");
        PaperDesk desk = new PaperDesk(store, new PaperFakes.Sources(), PaperFakes::shippedCatalog, () -> config,
                Runnable::run, ZoneOffset.UTC);
        talk = new PaperTalk(desk, mapId -> mapId == HENESYS, any -> onMap, event -> {
            spoken++;
            return heard;
        }, null);
    }

    /** This week's stored issue: three stories, the first about {@code name}. */
    private void keep(String name) {
        List<PaperIssue.Story> stories = new ArrayList<>();
        for (String who : List.of(name, "Second", "Third")) {
            stories.add(new PaperIssue.Story("town.wedding", 1000 - stories.size(), who + " is married", "body",
                    who + " got married", List.of(who)));
        }
        PaperIssue issue = new PaperIssue(WEEK, ISSUED, List.of(new PaperIssue.Section("town", "Town", stories)));
        store.issues.put(WEEK, new PaperDesk.Stored(WEEK, ISSUED, issue.toJson()));
    }

    @Test
    void eachTopHeadlineIsSaidOncePerTownMapPerHour() {
        long now = ISSUED + MINUTE;
        assertTrue(talk.talk(session, now));
        assertTrue(talk.talk(session, now + MINUTE));
        assertTrue(talk.talk(session, now + 2 * MINUTE));
        assertFalse(talk.talk(session, now + 3 * MINUTE), "all three were said on this map within the hour");
        assertEquals(3, spoken);
        assertTrue(talk.talk(session, now + 61 * MINUTE), "an hour on, the first headline again");
    }

    @Test
    void aHeadlineThatDidNotGoOutIsTriedAgain() {
        heard = false;
        assertFalse(talk.talk(session, ISSUED + MINUTE), "its cooldown or the map's budget: the idle line is said");
        heard = true;
        assertTrue(talk.talk(session, ISSUED + 2 * MINUTE));
        assertEquals(2, spoken);
    }

    @Test
    void nothingOutsideTownWithoutAPlayerAfterTheFirstDayOrWhileOff() {
        session.mapId = FIELD;
        assertFalse(talk.talk(session, ISSUED + MINUTE), "not a town");
        session.mapId = HENESYS;
        onMap.clear();
        assertFalse(talk.talk(session, ISSUED + MINUTE), "nobody to hear it");
        onMap.add(mock(Character.class));
        assertFalse(talk.talk(session, ISSUED + 24 * 60 * MINUTE), "the issue's first day is over");
        config.PAPER_ENABLED = false;
        assertFalse(talk.talk(session, ISSUED + MINUTE));
        assertEquals(0, spoken);
    }

    @Test
    void theWeeksIssueComposedAgainIsTalkedAboutFromTheStart() {
        long now = ISSUED + MINUTE;
        for (int i = 0; i < 3; i++) {
            assertTrue(talk.talk(session, now + i * MINUTE));
        }
        assertFalse(talk.talk(session, now + 3 * MINUTE));
        keep("Zorvane"); // a GM's delete and "!paper issue": same week, same issue time, other stories
        assertTrue(talk.talk(session, now + 15 * MINUTE), "the desk reads the new issue after its ten-minute cache");
    }
}
