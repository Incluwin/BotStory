package client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class SkillNameTest {
    @Test
    void namesComeFromStringWz() {
        assertEquals("Power Strike", SkillFactory.getSkillName(1001004));
        assertEquals("Three Snails", SkillFactory.getSkillName(1000)); // stored as 0001000
        assertNull(SkillFactory.getSkillName(99_999_999));
    }
}
