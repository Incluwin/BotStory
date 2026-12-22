package net.server.channel.handlers;

import client.Character;
import client.Client;
import config.YamlConfig;
import net.packet.InPacket;
import net.server.Server;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import server.CashShop;
import tools.DatabaseConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class MtsBuyTest {
    private final boolean shippedMts = YamlConfig.config.server.USE_MTS;
    private final Client client = mock(Client.class);
    private final Character buyer = mock(Character.class);
    private final CashShop cash = mock(CashShop.class);
    private final Connection con = mock(Connection.class);
    private final PreparedStatement claim = mock(PreparedStatement.class);
    private final PreparedStatement credit = mock(PreparedStatement.class);

    @BeforeEach
    void aBuyerInTheCashShop() {
        when(client.getPlayer()).thenReturn(buyer);
        when(buyer.getCashShop()).thenReturn(cash);
        when(cash.isOpened()).thenReturn(true);
    }

    @AfterEach
    void restore() {
        YamlConfig.config.server.USE_MTS = shippedMts;
    }

    @Test
    void theHandlerDoesNothingWhileTheMtsIsOff() {
        YamlConfig.config.server.USE_MTS = false;
        InPacket packet = mock(InPacket.class);

        new MTSHandler().handlePacket(packet, client);

        verifyNoInteractions(packet, cash);
    }

    @Test
    void theBuyersPriceDoesNotWrapAround() {
        assertEquals(230L, MTSHandler.buyerPrice(119)); // the 10% rounds down
        assertEquals(2_200_000_100L, MTSHandler.buyerPrice(2_000_000_000));
    }

    @Test
    void aHugeListingCannotBeBoughtForNothing() throws SQLException {
        listing(2_000_000_000);
        when(cash.getCash(CashShop.NX_PREPAID)).thenReturn(0);

        assertFalse(buy());

        verify(cash, never()).gainCash(anyInt(), anyInt());
        verify(claim, never()).executeUpdate();
    }

    @Test
    void aSaleMovesTheItemAndTheNxTogether() throws SQLException {
        listing(1_000);
        when(cash.getCash(CashShop.NX_PREPAID)).thenReturn(1_200);
        when(claim.executeUpdate()).thenReturn(1);
        when(credit.executeUpdate()).thenReturn(1);

        assertTrue(buy());

        verify(con).commit();
        verify(cash).gainCash(CashShop.NX_PREPAID, -1_200);
    }

    @Test
    void aSellerWhoCannotBePaidUndoesTheSale() throws SQLException {
        listing(1_000);
        when(cash.getCash(CashShop.NX_PREPAID)).thenReturn(1_200);
        when(claim.executeUpdate()).thenReturn(1);
        when(credit.executeUpdate()).thenReturn(0);

        assertFalse(buy());

        verify(con).rollback();
        verify(con, never()).commit();
        verify(cash, never()).gainCash(anyInt(), anyInt());
    }

    private void listing(int price) throws SQLException {
        PreparedStatement select = mock(PreparedStatement.class);
        ResultSet row = mock(ResultSet.class);
        when(row.next()).thenReturn(true);
        when(row.getInt("price")).thenReturn(price);
        when(row.getInt("seller")).thenReturn(55);
        when(select.executeQuery()).thenReturn(row);
        when(con.prepareStatement(anyString())).thenReturn(mock(PreparedStatement.class));
        when(con.prepareStatement(contains("SELECT seller, price"))).thenReturn(select);
        when(con.prepareStatement(contains("UPDATE mts_items"))).thenReturn(claim);
        when(con.prepareStatement(contains("UPDATE accounts"))).thenReturn(credit);
    }

    private boolean buy() {
        Server server = mock(Server.class);
        when(server.getAllChannels()).thenReturn(List.of());
        try (MockedStatic<DatabaseConnection> db = mockStatic(DatabaseConnection.class);
             MockedStatic<Server> servers = mockStatic(Server.class)) {
            db.when(DatabaseConnection::getConnection).thenReturn(con);
            servers.when(Server::getInstance).thenReturn(server);
            return MTSHandler.buyListing(client, 9);
        }
    }
}
