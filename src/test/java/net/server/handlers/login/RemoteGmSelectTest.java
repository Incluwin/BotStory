package net.server.handlers.login;

import client.Client;
import net.PacketHandler;
import net.packet.InPacket;
import net.server.Server;
import net.server.coordinator.session.GmLoginSecurity;
import net.server.coordinator.session.SessionCoordinator;
import net.server.coordinator.session.SessionCoordinator.AntiMulticlientResult;
import net.server.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockedStatic;

import java.util.stream.Stream;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Every packet that can send a client into the game with a character goes through the loopback-only GM rule. */
class RemoteGmSelectTest {
    private static Stream<PacketHandler> selectHandlers() {
        return Stream.of(new CharSelectedHandler(), new CharSelectedWithPicHandler(), new RegisterPicHandler(),
                new ViewAllCharSelectedHandler(), new ViewAllCharSelectedWithPicHandler(),
                new ViewAllCharRegisterPicHandler());
    }

    @ParameterizedTest
    @MethodSource("selectHandlers")
    void aRemoteGmSelectionIsRefusedByEveryHandler(PacketHandler handler) {
        Client client = client();

        select(handler, client, true);

        verify(client, never()).setCharacterOnSessionTransitionState(anyInt());
        verify(client, never()).setPic(any());
    }

    @ParameterizedTest
    @MethodSource("selectHandlers")
    void anyOtherSelectionStillEntersTheGame(PacketHandler handler) {
        Client client = client();

        select(handler, client, false);

        verify(client).setCharacterOnSessionTransitionState(anyInt());
    }

    @Test
    void registeringAPicFromViewAllDoesNotReplaceTheOneTheAccountHas() {
        Client client = client();
        when(client.getPic()).thenReturn("secret1");

        select(new ViewAllCharRegisterPicHandler(), client, false);

        verify(client, never()).setPic(any());
        verify(client, never()).setCharacterOnSessionTransitionState(anyInt());
    }

    private static Client client() {
        Client client = mock(Client.class);
        when(client.checkPic(any())).thenReturn(true);
        return client;
    }

    private static void select(PacketHandler handler, Client client, boolean remoteGm) {
        InPacket packet = mock(InPacket.class);
        when(packet.readInt()).thenReturn(77);
        when(packet.readString()).thenReturn("0123456789AB_01234567"); // a valid host string
        World world = mock(World.class);
        when(world.getChannelsSize()).thenReturn(1);
        when(client.getWorldServer()).thenReturn(world);
        Server server = mock(Server.class);
        when(server.haveCharacterEntry(any(), anyInt())).thenReturn(true);
        when(server.getWorld(anyInt())).thenReturn(world);
        when(server.getInetSocket(any(), anyInt(), anyInt())).thenReturn(new String[]{"127.0.0.1", "7575"});
        SessionCoordinator sessions = mock(SessionCoordinator.class);
        when(sessions.attemptGameSession(any(), anyInt(), any())).thenReturn(AntiMulticlientResult.SUCCESS);
        try (MockedStatic<Server> servers = mockStatic(Server.class);
             MockedStatic<SessionCoordinator> coordinators = mockStatic(SessionCoordinator.class);
             MockedStatic<GmLoginSecurity> gm = mockStatic(GmLoginSecurity.class)) {
            servers.when(Server::getInstance).thenReturn(server);
            coordinators.when(SessionCoordinator::getInstance).thenReturn(sessions);
            gm.when(() -> GmLoginSecurity.blockIfGmFromRemote(any(), anyInt())).thenReturn(remoteGm);
            handler.handlePacket(packet, client);
        }
    }
}
