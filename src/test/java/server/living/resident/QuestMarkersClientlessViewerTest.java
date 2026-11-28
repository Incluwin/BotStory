package server.living.resident;

import client.Character;
import client.Client;
import config.LivingWorldConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import server.agents.integration.AgentRuntimeIdentityRuntime;
import server.agents.runtime.AgentRuntimeEntry;
import server.integration.AgentPresence;
import server.living.LivingWorld;
import server.living.config.Content.Persona;
import server.living.quest.QuestLedger;
import server.living.quest.QuestMarkers;
import server.maps.MapleMap;
import server.mods.ServerMods;

import java.awt.Point;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * A character with no client on a Resident's map (live 2026-11-26: a citizen's logged-off character put back on a map,
 * its client cleared five minutes after the logout) is not an Agent, so both marker pulses sent to it and failed on
 * every run, before reaching the players behind it. Lives in this package for the Resident session's constructor.
 */
class QuestMarkersClientlessViewerTest {
    private final LivingWorld world = mock(LivingWorld.class);
    private final MapleMap map = mock(MapleMap.class);
    private final Character ghost = mock(Character.class);
    private final Character player = mock(Character.class);
    private MockedStatic<AgentRuntimeIdentityRuntime> identity;
    private MockedStatic<AgentPresence> agentPresence;
    private MockedStatic<ServerMods> serverMods;
    private QuestMarkers markers;

    @BeforeEach
    void setUp() {
        Character resident = mock(Character.class);
        when(resident.getId()).thenReturn(900);
        when(resident.getMap()).thenReturn(map);
        when(resident.getPosition()).thenReturn(new Point(100, 200));
        when(map.getId()).thenReturn(100000000);
        when(map.getAllPlayers()).thenReturn(List.of(resident, ghost, player)); // the client-less one first
        when(ghost.getId()).thenReturn(1);
        when(ghost.getClient()).thenReturn(null);
        doThrow(new NullPointerException("this.client is null")).when(ghost).sendPacket(any()); // as Character does
        when(player.getId()).thenReturn(2);
        when(player.getClient()).thenReturn(mock(Client.class));

        AgentRuntimeEntry entry = mock(AgentRuntimeEntry.class);
        identity = mockStatic(AgentRuntimeIdentityRuntime.class);
        identity.when(() -> AgentRuntimeIdentityRuntime.bot(entry)).thenReturn(resident);
        agentPresence = mockStatic(AgentPresence.class);
        agentPresence.when(() -> AgentPresence.isAgent(any())).thenAnswer(call -> call.getArgument(0) == resident);
        ServerMods mods = mock(ServerMods.class);
        when(mods.isOn(ServerMods.RESIDENT_FILES)).thenReturn(true);
        serverMods = mockStatic(ServerMods.class);
        serverMods.when(ServerMods::get).thenReturn(mods);

        Persona fenna = mock(Persona.class);
        when(fenna.id()).thenReturn("fenna");
        ResidentRuntime.Session session = new ResidentRuntime.Session(fenna, 900);
        session.entry = entry;
        ResidentRuntime residents = mock(ResidentRuntime.class);
        when(residents.sessions()).thenReturn(List.of(session));
        QuestLedger quests = mock(QuestLedger.class);
        when(quests.readyToHandIn(any(), any())).thenReturn(true); // every viewer has a marker to draw
        when(world.config()).thenReturn(new LivingWorldConfig());
        when(world.residents()).thenReturn(residents);
        when(world.quests()).thenReturn(quests);
        markers = new QuestMarkers(world);
    }

    @AfterEach
    void tearDown() {
        identity.close();
        agentPresence.close();
        serverMods.close();
    }

    @Test
    void theIconPulseSkipsAViewerWithNoClientAndStillReachesThePlayer() {
        assertDoesNotThrow(markers::tick);
        verify(ghost, never()).sendPacket(any());
        verify(player, times(1)).sendPacket(any());
    }

    @Test
    void theHitboxPulseSkipsAViewerWithNoClientAndStillReachesThePlayer() {
        assertDoesNotThrow(markers::trackHitboxes);
        verify(ghost, never()).sendPacket(any());
        verify(player, times(1)).sendPacket(any());
    }
}
