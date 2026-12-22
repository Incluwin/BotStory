package scripting.npc;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import scripting.AbstractScriptManager;

import javax.script.Invocable;
import javax.script.ScriptEngine;
import javax.script.ScriptException;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** NPCs that sell or make something: they take the payment and give the goods, or do neither. */
class ShopScriptPaymentTest {
    private static final int ROCK = 4006000;

    /** What a script needs of cm; {@code ledger} records what it took and gave. */
    private static final String CM = """
            var ledger = [], meso = 0, room = true, items = {};
            var cm = {
                getMeso: function () { return meso; },
                gainMeso: function (n) { ledger.push('meso ' + n); },
                gainItem: function (id, n) { ledger.push('item ' + id + ' ' + n); },
                canHold: function () { return room; },
                haveItem: function (id) { return items[id] === true || items.all === true; },
                isQuestCompleted: function () { return true; },
                getLevel: function () { return 100; },
                getPlayer: function () { return {setCS: function () {}, getLevel: function () { return 100; }, isCygnus: function () { return false; }}; },
                sendNext: function () {}, sendOk: function () {}, sendSimple: function () {},
                sendYesNo: function () {}, sendGetNumber: function () {}, dispose: function () {}
            };
            """;

    private static final class Scripts extends AbstractScriptManager {
        ScriptEngine load(String path) {
            return getInvocableScriptEngine(path);
        }
    }

    @BeforeAll
    static void muteGraal() {
        System.setProperty("polyglot.engine.WarnInterpreterOnly", "false");
    }

    @Test
    void alcasterGivesNothingToAPlayerWhoCannotPay() throws Exception {
        assertEquals("", alcaster(499_999, true));
    }

    @Test
    void alcasterKeepsThePaymentOfAPlayerWithNoRoom() throws Exception {
        assertEquals("", alcaster(500_000, false));
    }

    @Test
    void alcasterSellsToAPlayerWhoCanPay() throws Exception {
        assertEquals("meso -500000,item " + ROCK + " 100", alcaster(500_000, true));
    }

    private static String alcaster(int meso, boolean room) throws Exception {
        ScriptEngine script = talk("npc/2020005.js", meso, room);
        next(script, 1, 2); // the Magic Rock, 5,000 each
        next(script, 1, 100);
        next(script, 1, 0);
        return ledger(script);
    }

    @Test
    void theFairyTakesNothingWithoutRoomForTheStone() throws Exception {
        assertEquals("", moonRock(false));
        assertEquals("meso -10000,item 4011000 -1,item 4011001 -1,item 4011002 -1,item 4011003 -1,item 4011004 -1,"
                + "item 4011005 -1,item 4011006 -1,item 4011007 1", moonRock(true));
    }

    private static String moonRock(boolean room) throws Exception {
        ScriptEngine script = talk("npc/1032100.js", 10_000, room);
        script.eval("items.all = true");
        next(script, 1, 0);
        next(script, 1, 0);
        next(script, 1, 0);
        return ledger(script);
    }

    @Test
    void theGloveMakerHandsOverTheGloveAStimulatorWorkedOn() throws Exception {
        ScriptEngine script = talk("npc/2040020.js", 1_000_000, true);
        script.eval("items.all = true; Math.random = function () { return 0.5; }"); // not the 1 in 10 that ruins it
        next(script, 1, 5); // a warrior glove with a stimulator
        next(script, 1, 0);
        next(script, 1, 0);

        assertEquals("item 1082007 -1,item 4011001 -1,meso -18000,item 4130000 -1,item 1082005 1", ledger(script));
    }

    private static ScriptEngine talk(String path, int meso, boolean room) throws Exception {
        ScriptEngine script = new Scripts().load(path);
        script.eval(CM + "meso = " + meso + "; room = " + room + ";");
        ((Invocable) script).invokeFunction("start");
        return script;
    }

    private static void next(ScriptEngine script, int mode, int selection) throws ScriptException, NoSuchMethodException {
        ((Invocable) script).invokeFunction("action", mode, 0, selection);
    }

    private static String ledger(ScriptEngine script) throws ScriptException {
        return String.valueOf(script.eval("ledger.join(',')"));
    }
}
