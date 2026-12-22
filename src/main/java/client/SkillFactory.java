/*
	This file is part of the OdinMS Maple Story Server
    Copyright (C) 2008 Patrick Huy <patrick.huy@frz.cc>
		       Matthias Butz <matze@odinms.de>
		       Jan Christian Meyer <vimes@odinms.de>

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as
    published by the Free Software Foundation version 3 as published by
    the Free Software Foundation. You may not use, modify or distribute
    this program under any other version of the GNU Affero General Public
    License.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <http://www.gnu.org/licenses/>.
*/
package client;

import constants.skills.Aran;
import constants.skills.Archer;
import constants.skills.Assassin;
import constants.skills.Bandit;
import constants.skills.Beginner;
import constants.skills.Bishop;
import constants.skills.BlazeWizard;
import constants.skills.Bowmaster;
import constants.skills.Buccaneer;
import constants.skills.ChiefBandit;
import constants.skills.Cleric;
import constants.skills.Corsair;
import constants.skills.Crossbowman;
import constants.skills.Crusader;
import constants.skills.DarkKnight;
import constants.skills.DawnWarrior;
import constants.skills.DragonKnight;
import constants.skills.Evan;
import constants.skills.FPArchMage;
import constants.skills.FPMage;
import constants.skills.FPWizard;
import constants.skills.Fighter;
import constants.skills.GM;
import constants.skills.Gunslinger;
import constants.skills.Hermit;
import constants.skills.Hero;
import constants.skills.Hunter;
import constants.skills.ILArchMage;
import constants.skills.ILMage;
import constants.skills.ILWizard;
import constants.skills.Legend;
import constants.skills.Magician;
import constants.skills.Marauder;
import constants.skills.Marksman;
import constants.skills.NightLord;
import constants.skills.NightWalker;
import constants.skills.Noblesse;
import constants.skills.Page;
import constants.skills.Paladin;
import constants.skills.Pirate;
import constants.skills.Priest;
import constants.skills.Ranger;
import constants.skills.Rogue;
import constants.skills.Shadower;
import constants.skills.Sniper;
import constants.skills.Spearman;
import constants.skills.SuperGM;
import constants.skills.ThunderBreaker;
import constants.skills.Warrior;
import constants.skills.WhiteKnight;
import constants.skills.WindArcher;
import provider.Data;
import provider.DataDirectoryEntry;
import provider.DataFileEntry;
import provider.DataProvider;
import provider.DataProviderFactory;
import provider.DataTool;
import provider.wz.WZFiles;
import server.StatEffect;
import server.life.Element;

import java.awt.Point;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class SkillFactory {
    private static volatile Map<Integer, Skill> skills = new HashMap<>();
    private static final DataProvider datasource = DataProviderFactory.getDataProvider(WZFiles.SKILL);

    public static Skill getSkill(int id) {
        return skills.get(id);
    }

    public static void loadAllSkills() {
        final Map<Integer, Skill> loadedSkills = new HashMap<>();
        final DataDirectoryEntry root = datasource.getRoot();
        for (DataFileEntry topDir : root.getFiles()) { // Loop thru jobs
            if (topDir.getName().length() <= 8) {
                for (Data data : datasource.getData(topDir.getName())) { // Loop thru each jobs
                    if (data.getName().equals("skill")) {
                        for (Data data2 : data) { // Loop thru each jobs
                            if (data2 != null) {
                                int skillId = Integer.parseInt(data2.getName());
                                loadedSkills.put(skillId, loadFromData(skillId, data2));
                            }
                        }
                    }
                }
            }
        }

        skills = loadedSkills;
    }

    private static Skill loadFromData(int id, Data data) {
        Skill ret = new Skill(id);
        boolean isBuff = false;
        int skillType = DataTool.getInt("skillType", data, -1);
        ret.setSkillType(skillType);
        String elem = DataTool.getString("elemAttr", data, null);
        if (elem != null) {
            ret.setElement(Element.getFromChar(elem.charAt(0)));
        } else {
            ret.setElement(Element.NEUTRAL);
        }
        boolean hasExplicitAction = loadExplicitSkillActions(ret, data);
        Data effect = data.getChildByPath("effect");
        if (skillType != -1) {
            if (skillType == 2) {
                isBuff = true;
            }
        } else {
            Data action_ = data.getChildByPath("action");
            boolean action = false;
            if (action_ == null) {
                if (data.getChildByPath("prepare/action") != null) {
                    action = true;
                } else {
                    switch (id) {
                        case Gunslinger.INVISIBLE_SHOT:
                        case Corsair.HYPNOTIZE:
                            action = true;
                            break;
                    }
                }
            } else {
                action = true;
            }
            action |= hasExplicitAction;
            ret.setAction(action);
            Data hit = data.getChildByPath("hit");
            Data ball = data.getChildByPath("ball");
            isBuff = effect != null && hit == null && ball == null;
            isBuff |= action_ != null && DataTool.getString("0", action_, "").equals("alert2");
            switch (id) {
                case Hero.RUSH:
                case Paladin.RUSH:
                case DarkKnight.RUSH:
                case DragonKnight.SACRIFICE:
                case FPMage.EXPLOSION:
                case FPMage.POISON_MIST:
                case Cleric.HEAL:
                case Ranger.MORTAL_BLOW:
                case Sniper.MORTAL_BLOW:
                case Assassin.DRAIN:
                case Hermit.SHADOW_WEB:
                case Bandit.STEAL:
                case Shadower.SMOKE_SCREEN:
                case SuperGM.HEAL_PLUS_DISPEL:
                case Hero.MONSTER_MAGNET:
                case Paladin.MONSTER_MAGNET:
                case DarkKnight.MONSTER_MAGNET:
                case Evan.ICE_BREATH:
                case Evan.FIRE_BREATH:
                case Gunslinger.RECOIL_SHOT:
                case Marauder.ENERGY_DRAIN:
                case BlazeWizard.FLAME_GEAR:
                case NightWalker.SHADOW_WEB:
                case NightWalker.POISON_BOMB:
                case NightWalker.VAMPIRE:
                case ChiefBandit.CHAKRA:
                case Aran.COMBAT_STEP:
                case Evan.RECOVERY_AURA:
                    isBuff = false;
                    break;
                case Beginner.RECOVERY:
                case Beginner.NIMBLE_FEET:
                case Beginner.MONSTER_RIDER:
                case Beginner.ECHO_OF_HERO:
                case Beginner.MAP_CHAIR:
                case Warrior.IRON_BODY:
                case Fighter.AXE_BOOSTER:
                case Fighter.POWER_GUARD:
                case Fighter.RAGE:
                case Fighter.SWORD_BOOSTER:
                case Crusader.ARMOR_CRASH:
                case Crusader.COMBO:
                case Hero.ENRAGE:
                case Hero.HEROS_WILL:
                case Hero.MAPLE_WARRIOR:
                case Hero.STANCE:
                case Page.BW_BOOSTER:
                case Page.POWER_GUARD:
                case Page.SWORD_BOOSTER:
                case Page.THREATEN:
                case WhiteKnight.BW_FIRE_CHARGE:
                case WhiteKnight.BW_ICE_CHARGE:
                case WhiteKnight.BW_LIT_CHARGE:
                case WhiteKnight.MAGIC_CRASH:
                case WhiteKnight.SWORD_FIRE_CHARGE:
                case WhiteKnight.SWORD_ICE_CHARGE:
                case WhiteKnight.SWORD_LIT_CHARGE:
                case Paladin.BW_HOLY_CHARGE:
                case Paladin.HEROS_WILL:
                case Paladin.MAPLE_WARRIOR:
                case Paladin.STANCE:
                case Paladin.SWORD_HOLY_CHARGE:
                case Spearman.HYPER_BODY:
                case Spearman.IRON_WILL:
                case Spearman.POLEARM_BOOSTER:
                case Spearman.SPEAR_BOOSTER:
                case DragonKnight.DRAGON_BLOOD:
                case DragonKnight.POWER_CRASH:
                case DarkKnight.AURA_OF_BEHOLDER:
                case DarkKnight.BEHOLDER:
                case DarkKnight.HEROS_WILL:
                case DarkKnight.HEX_OF_BEHOLDER:
                case DarkKnight.MAPLE_WARRIOR:
                case DarkKnight.STANCE:
                case Magician.MAGIC_GUARD:
                case Magician.MAGIC_ARMOR:
                case FPWizard.MEDITATION:
                case FPWizard.SLOW:
                case FPMage.SEAL:
                case FPMage.SPELL_BOOSTER:
                case FPArchMage.HEROS_WILL:
                case FPArchMage.INFINITY:
                case FPArchMage.MANA_REFLECTION:
                case FPArchMage.MAPLE_WARRIOR:
                case ILWizard.MEDITATION:
                case ILMage.SEAL:
                case ILWizard.SLOW:
                case ILMage.SPELL_BOOSTER:
                case ILArchMage.HEROS_WILL:
                case ILArchMage.INFINITY:
                case ILArchMage.MANA_REFLECTION:
                case ILArchMage.MAPLE_WARRIOR:
                case Cleric.INVINCIBLE:
                case Cleric.BLESS:
                case Priest.DISPEL:
                case Priest.DOOM:
                case Priest.HOLY_SYMBOL:
                case Priest.MYSTIC_DOOR:
                case Bishop.HEROS_WILL:
                case Bishop.HOLY_SHIELD:
                case Bishop.INFINITY:
                case Bishop.MANA_REFLECTION:
                case Bishop.MAPLE_WARRIOR:
                case Archer.FOCUS:
                case Hunter.BOW_BOOSTER:
                case Hunter.SOUL_ARROW:
                case Ranger.PUPPET:
                case Bowmaster.CONCENTRATE:
                case Bowmaster.HEROS_WILL:
                case Bowmaster.MAPLE_WARRIOR:
                case Bowmaster.SHARP_EYES:
                case Crossbowman.CROSSBOW_BOOSTER:
                case Crossbowman.SOUL_ARROW:
                case Sniper.PUPPET:
                case Marksman.BLIND:
                case Marksman.HEROS_WILL:
                case Marksman.MAPLE_WARRIOR:
                case Marksman.SHARP_EYES:
                case Rogue.DARK_SIGHT:
                case Assassin.CLAW_BOOSTER:
                case Assassin.HASTE:
                case Hermit.MESO_UP:
                case Hermit.SHADOW_PARTNER:
                case NightLord.HEROS_WILL:
                case NightLord.MAPLE_WARRIOR:
                case NightLord.NINJA_AMBUSH:
                case NightLord.SHADOW_STARS:
                case Bandit.DAGGER_BOOSTER:
                case Bandit.HASTE:
                case ChiefBandit.MESO_GUARD:
                case ChiefBandit.PICKPOCKET:
                case Shadower.HEROS_WILL:
                case Shadower.MAPLE_WARRIOR:
                case Shadower.NINJA_AMBUSH:
                case Pirate.DASH:
                case Marauder.TRANSFORMATION:
                case Buccaneer.SUPER_TRANSFORMATION:
                case Corsair.BATTLE_SHIP:
                case GM.HIDE:
                case SuperGM.HASTE:
                case SuperGM.HOLY_SYMBOL:
                case SuperGM.BLESS:
                case SuperGM.HIDE:
                case SuperGM.HYPER_BODY:
                case Noblesse.BLESSING_OF_THE_FAIRY:
                case Noblesse.ECHO_OF_HERO:
                case Noblesse.MONSTER_RIDER:
                case Noblesse.NIMBLE_FEET:
                case Noblesse.RECOVERY:
                case Noblesse.MAP_CHAIR:
                case DawnWarrior.COMBO:
                case DawnWarrior.FINAL_ATTACK:
                case DawnWarrior.IRON_BODY:
                case DawnWarrior.RAGE:
                case DawnWarrior.SOUL:
                case DawnWarrior.SOUL_CHARGE:
                case DawnWarrior.SWORD_BOOSTER:
                case BlazeWizard.ELEMENTAL_RESET:
                case BlazeWizard.FLAME:
                case BlazeWizard.IFRIT:
                case BlazeWizard.MAGIC_ARMOR:
                case BlazeWizard.MAGIC_GUARD:
                case BlazeWizard.MEDITATION:
                case BlazeWizard.SEAL:
                case BlazeWizard.SLOW:
                case BlazeWizard.SPELL_BOOSTER:
                case WindArcher.BOW_BOOSTER:
                case WindArcher.EAGLE_EYE:
                case WindArcher.FINAL_ATTACK:
                case WindArcher.FOCUS:
                case WindArcher.PUPPET:
                case WindArcher.SOUL_ARROW:
                case WindArcher.STORM:
                case WindArcher.WIND_WALK:
                case NightWalker.CLAW_BOOSTER:
                case NightWalker.DARKNESS:
                case NightWalker.DARK_SIGHT:
                case NightWalker.HASTE:
                case NightWalker.SHADOW_PARTNER:
                case ThunderBreaker.DASH:
                case ThunderBreaker.ENERGY_CHARGE:
                case ThunderBreaker.ENERGY_DRAIN:
                case ThunderBreaker.KNUCKLER_BOOSTER:
                case ThunderBreaker.LIGHTNING:
                case ThunderBreaker.SPARK:
                case ThunderBreaker.LIGHTNING_CHARGE:
                case ThunderBreaker.SPEED_INFUSION:
                case ThunderBreaker.TRANSFORMATION:
                case Legend.BLESSING_OF_THE_FAIRY:
                case Legend.AGILE_BODY:
                case Legend.ECHO_OF_HERO:
                case Legend.RECOVERY:
                case Legend.MONSTER_RIDER:
                case Legend.MAP_CHAIR:
                case Aran.MAPLE_WARRIOR:
                case Aran.HEROS_WILL:
                case Aran.POLEARM_BOOSTER:
                case Aran.COMBO_DRAIN:
                case Aran.SNOW_CHARGE:
                case Aran.BODY_PRESSURE:
                case Aran.SMART_KNOCKBACK:
                case Aran.COMBO_BARRIER:
                case Aran.COMBO_ABILITY:
                case Evan.BLESSING_OF_THE_FAIRY:
                case Evan.RECOVERY:
                case Evan.NIMBLE_FEET:
                case Evan.HEROS_WILL:
                case Evan.ECHO_OF_HERO:
                case Evan.MAGIC_BOOSTER:
                case Evan.MAGIC_GUARD:
                case Evan.ELEMENTAL_RESET:
                case Evan.MAPLE_WARRIOR:
                case Evan.MAGIC_RESISTANCE:
                case Evan.MAGIC_SHIELD:
                case Evan.SLOW:
                    isBuff = true;
                    break;
            }
        }

        int lvlIdx = 1;
        for (Data level : data.getChildByPath("level")) {
            StatEffect lvlEffect = StatEffect.loadSkillEffectFromData(level, id, isBuff);
            lvlEffect.setLevel(lvlIdx++);
            ret.addLevelEffect(lvlEffect);
        }
        if (hasExplicitAction && !ret.getAction()) {
            ret.setAction(true);
        }
        ret.setAnimationTime(0);
        if (effect != null) {
            for (Data effectEntry : effect) {
                ret.incAnimationTime(DataTool.getIntConvert("delay", effectEntry, 0));
            }
        }
        // The keydown frames are the charge a player holds through before the attack is sent.
        int keydownTime = 0;
        Data keydown = data.getChildByPath("keydown");
        if (keydown != null) {
            for (Data keydownEntry : keydown) {
                keydownTime += DataTool.getIntConvert("delay", keydownEntry, 0);
            }
        }
        ret.setKeydownTime(keydownTime);
        Data afterimage = data.getChildByPath("afterimage");
        if (afterimage != null) {
            for (Data weaponAfterimage : afterimage) {
                List<String> actions = new ArrayList<>();
                Rectangle box = null;
                for (Data action : weaponAfterimage) {
                    actions.add(action.getName());
                    if (box == null) {
                        box = afterimageBox(action);
                    }
                }
                ret.setAfterimageActions(weaponAfterimage.getName(), actions);
                if (box != null) {
                    ret.setAfterimageBox(weaponAfterimage.getName(), box);
                }
            }
        }
        Data finalAttack = data.getChildByPath("finalAttack");
        if (finalAttack != null) {
            for (Data finalAttackSkill : finalAttack) {
                Set<Integer> weaponTypes = new HashSet<>();
                for (Data weaponType : finalAttackSkill) {
                    weaponTypes.add(DataTool.getInt(weaponType, 0));
                }
                ret.setFinalAttack(Integer.parseInt(finalAttackSkill.getName()), weaponTypes);
            }
        }
        ret.setSummonAttack(loadSummonAttack(data.getChildByPath("summon/attack1")));
        return ret;
    }

    /** The lt/rb box under one afterimage action node, as stored (facing left); null without both. */
    static Rectangle afterimageBox(Data action) {
        Data lt = action.getChildByPath("lt");
        Data rb = action.getChildByPath("rb");
        if (lt == null || rb == null || !(lt.getData() instanceof Point l) || !(rb.getData() instanceof Point r)
                || r.x <= l.x || r.y <= l.y) {
            return null;
        }
        return new Rectangle(l.x, l.y, r.x - l.x, r.y - l.y);
    }

    private static Skill.SummonAttack loadSummonAttack(Data attack) {
        if (attack == null) {
            return null;
        }
        int cycleMs = 0;
        for (Data frame : attack) {
            if (frame.getName().chars().allMatch(java.lang.Character::isDigit)) {
                cycleMs += DataTool.getIntConvert("delay", frame, 0);
            }
        }
        Data info = attack.getChildByPath("info");
        int hitAfterMs = info == null ? 0 : DataTool.getIntConvert("attackAfter", info, 0);
        int mobCount = info == null ? 1 : DataTool.getIntConvert("mobCount", info, 1);
        Data range = info == null ? null : info.getChildByPath("range");
        java.awt.Rectangle box = null;
        int radius = 0;
        java.awt.Point origin = new java.awt.Point(0, 0);
        if (range != null) {
            java.awt.Point lt = DataTool.getPoint("lt", range, null);
            java.awt.Point rb = DataTool.getPoint("rb", range, null);
            if (lt != null && rb != null) {
                box = new java.awt.Rectangle(lt.x, lt.y, rb.x - lt.x, rb.y - lt.y);
            }
            radius = DataTool.getIntConvert("r", range, 0);
            origin = DataTool.getPoint("sp", range, origin);
        }
        return new Skill.SummonAttack(Math.max(1, cycleMs), Math.max(0, hitAfterMs), Math.max(1, mobCount),
                box, radius, origin);
    }

    private static boolean loadExplicitSkillActions(Skill skill, Data data) {
        boolean hasExplicitAction = false;
        Data actionData = data.getChildByPath("action");
        if (actionData != null) {
            String action0 = DataTool.getString("0", actionData, null);
            String action1 = DataTool.getString("1", actionData, null);
            if (action0 != null && !action0.isBlank()) {
                skill.setAction0(action0);
                hasExplicitAction = true;
            }
            if (action1 != null && !action1.isBlank()) {
                skill.setAction1(action1);
                hasExplicitAction = true;
            }
            if (action0 != null && !action0.isBlank()) {
                return true;
            }
        }

        Data levelData = data.getChildByPath("level");
        if (levelData == null) {
            return hasExplicitAction;
        }

        for (Data level : levelData) {
            String action = DataTool.getString("action", level, null);
            if (action == null || action.isBlank()) {
                continue;
            }

            try {
                skill.addLevelAction(Integer.parseInt(level.getName()), action);
                hasExplicitAction = true;
            } catch (NumberFormatException ignored) {
                // Ignore unexpected non-numeric level entries.
            }
        }
        return hasExplicitAction;
    }

    private static final class SkillNames {
        /** Read once: String.wz's Skill.img is parsed whole on every getData, and Agents name a skill on every buff cast. */
        private static final Map<Integer, String> BY_ID = load();

        private static Map<Integer, String> load() {
            Map<Integer, String> names = new HashMap<>();
            for (Data skill : DataProviderFactory.getDataProvider(WZFiles.STRING).getData("Skill.img").getChildren()) {
                String name = DataTool.getString("name", skill, null);
                if (name != null && skill.getName().matches("\\d{7,8}")) { // the rest are job books ("000", "112")
                    names.put(Integer.parseInt(skill.getName()), name);
                }
            }
            return Map.copyOf(names);
        }
    }

    public static String getSkillName(int skillid) {
        return SkillNames.BY_ID.get(skillid);
    }

    /**
     * The tooltip line players see for one skill level (String.wz {@code h<level>}), or null. Servers
     * edit Skill.wz without touching String.wz, so this is what players are told, not what is computed.
     */
    public static String getSkillLevelTooltip(int skillid, int level) {
        Data data = DataProviderFactory.getDataProvider(WZFiles.STRING).getData("Skill.img");
        String key = String.valueOf(skillid);
        if (key.length() == 4) {
            key = "000" + key;
        }
        Data skill = data.getChildByPath(key);
        Data line = skill == null ? null : skill.getChildByPath("h" + level);
        return line == null ? null : DataTool.getString(line, null);
    }

    /**
     * Re-read every skill from Skill.wz and atomically swap the cache.
     *
     * The read path only touches the volatile {@code skills} reference,
     * so readers during reload see either the old or the new fully-built
     * map — never a torn/partial one. Clients already holding a Skill
     * reference for an active buff keep it; the next cast / re-cast picks
     * up the new effect data.
     */
    public static synchronized void reloadAllSkills() {
        loadAllSkills();
    }
}
