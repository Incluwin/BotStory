package client;

import org.junit.jupiter.api.Test;
import server.monitoring.CharacterSaveDiagnostics.SaveReason;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LogoutSaveRetryTest {
    @Test
    void aFailedLogoutSaveIsTriedAgain() {
        Character player = mock(Character.class);
        when(player.saveCharToDB(true, SaveReason.LOGOUT)).thenReturn(false, true);

        assertTrue(Client.saveOnLogout(player, 3, 0L));

        verify(player, times(2)).saveCharToDB(true, SaveReason.LOGOUT);
    }

    @Test
    void itGivesUpAfterItsAttempts() {
        Character player = mock(Character.class);

        assertFalse(Client.saveOnLogout(player, 3, 0L));

        verify(player, times(3)).saveCharToDB(true, SaveReason.LOGOUT);
    }
}
