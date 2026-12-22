package net.server.channel.handlers;

import client.Character;
import client.Client;
import net.packet.InPacket;
import net.server.PlayerStorage;
import net.server.Server;
import net.server.channel.Channel;
import net.server.coordinator.session.CharacterTransitions;
import net.server.world.World;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import service.NoteService;
import tools.PacketCreator;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PlayerLoggedinHandlerTest {
    @Test
    void shouldRejectLoginWhenClientLockCannotBeAcquired() {
        Client client = mock(Client.class);
        when(client.tryacquireClient()).thenReturn(false);

        assertFalse(PlayerLoggedinHandler.acquireClientForLogin(client));

        verify(client).sendPacket(PacketCreator.getAfterLoginError(10));
    }

    @Test
    void shouldContinueWhenClientLockIsAcquired() {
        Client client = mock(Client.class);
        when(client.tryacquireClient()).thenReturn(true);

        assertTrue(PlayerLoggedinHandler.acquireClientForLogin(client));
    }

    @Test
    void aConnectionFromAnotherAddressCannotTakeACharacterThatIsChangingChannel() {
        int victimId = 4_711;
        CharacterTransitions.getInstance().issue(victimId, "10.0.0.1");

        Client attacker = connection("10.0.0.2");
        login(attacker, victimId);
        verify(attacker).disconnect(true, false);
        verify(attacker, never()).setPlayer(any());
        verify(attacker, never()).setAccID(anyInt());

        Client owner = connection("10.0.0.1");
        when(owner.getLoginState()).thenReturn(Client.LOGIN_NOTLOGGEDIN); // stops right after the character is bound
        login(owner, victimId);
        verify(owner, never()).disconnect(true, false);
        verify(owner).setAccID(99);
    }

    private static Client connection(String remoteAddress) {
        Client client = mock(Client.class);
        when(client.tryacquireClient()).thenReturn(true);
        when(client.getRemoteAddress()).thenReturn(remoteAddress);
        return client;
    }

    private static void login(Client client, int characterId) {
        Character victim = mock(Character.class);
        when(victim.getAccountID()).thenReturn(99);
        Client victimClient = mock(Client.class);
        when(victim.getClient()).thenReturn(victimClient);
        PlayerStorage online = mock(PlayerStorage.class);
        when(online.getCharacterById(characterId)).thenReturn(victim);
        World world = mock(World.class);
        when(world.getPlayerStorage()).thenReturn(online);
        when(world.getChannel(anyInt())).thenReturn(mock(Channel.class));
        Server server = mock(Server.class);
        when(server.getWorld(anyInt())).thenReturn(world);
        when(server.validateCharacteridInTransition(any(), anyInt())).thenReturn(true); // USE_IP_VALIDATION off, as shipped
        InPacket packet = mock(InPacket.class);
        when(packet.readInt()).thenReturn(characterId);
        try (MockedStatic<Server> servers = mockStatic(Server.class)) {
            servers.when(Server::getInstance).thenReturn(server);
            new PlayerLoggedinHandler(mock(NoteService.class)).handlePacket(packet, client);
        }
    }
}
