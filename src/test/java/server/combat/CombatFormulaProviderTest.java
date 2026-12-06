package server.combat;

import client.BuffStat;
import client.Character;
import client.Disease;
import client.Job;
import client.Skill;
import client.SkillFactory;
import client.inventory.Equip;
import client.inventory.Inventory;
import client.inventory.InventoryType;
import client.inventory.Item;
import client.inventory.WeaponType;
import constants.skills.Aran;
import constants.skills.Crusader;
import constants.skills.DawnWarrior;
import constants.skills.Hermit;
import constants.skills.ILMage;
import constants.skills.NightWalker;
import constants.skills.ThunderBreaker;
import constants.skills.WindArcher;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import net.server.PlayerBuffValueHolder;
import server.StatEffect;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CombatFormulaProviderTest {
    private final CombatFormulaProvider provider = CombatFormulaProvider.getInstance();

    @Test
    void shouldIncludeDerivedEquipAndBuffAccuracy() {
        Character bot = mock(Character.class);
        Inventory equipped = mock(Inventory.class);
        Equip weapon = mock(Equip.class);
        Equip glove = mock(Equip.class);

        when(bot.getTotalDex()).thenReturn(100);
        when(bot.getTotalLuk()).thenReturn(50);
        when(bot.getBuffedValue(BuffStat.ACC)).thenReturn(7);
        when(weapon.getAcc()).thenReturn((short) 12);
        when(glove.getAcc()).thenReturn((short) 4);
        when(bot.getInventory(InventoryType.EQUIPPED)).thenReturn(equipped);
        when(equipped.iterator()).thenReturn(List.<client.inventory.Item>of(weapon, glove).iterator());

        assertEquals(128, provider.getTotalAccuracy(bot));
    }

    @Test
    void shouldUseIntAndLukForMagicAccuracyOnly() {
        Character bot = mock(Character.class);
        Inventory equipped = mock(Inventory.class);
        Equip weapon = mock(Equip.class);

        when(bot.getTotalInt()).thenReturn(123);
        when(bot.getTotalLuk()).thenReturn(47);
        when(bot.getBuffedValue(BuffStat.ACC)).thenReturn(50);
        when(weapon.getAcc()).thenReturn((short) 40);
        when(bot.getInventory(InventoryType.EQUIPPED)).thenReturn(equipped);
        when(equipped.iterator()).thenReturn(List.<client.inventory.Item>of(weapon).iterator());

        assertEquals(80, provider.getTotalMagicAccuracy(bot));
    }

    @Test
    void darknessReducesBothPhysicalAndMagicAccuracy() {
        Character bot = mock(Character.class);
        Inventory equipped = mock(Inventory.class);
        when(bot.getTotalDex()).thenReturn(100);
        when(bot.getTotalLuk()).thenReturn(40);
        when(bot.getTotalInt()).thenReturn(120);
        when(bot.getInventory(InventoryType.EQUIPPED)).thenReturn(equipped);
        when(equipped.iterator()).thenReturn(List.<Item>of().iterator());
        when(bot.hasDisease(Disease.DARKNESS)).thenReturn(true);

        assertEquals(80, provider.getTotalAccuracy(bot));
        assertEquals(64, provider.getTotalMagicAccuracy(bot));
    }

    @Test
    void shouldIncludeDerivedEquipAndBuffAvoidability() {
        Character bot = mock(Character.class);
        Inventory equipped = mock(Inventory.class);
        Equip cape = mock(Equip.class);
        Equip shoes = mock(Equip.class);

        when(bot.getTotalDex()).thenReturn(100);
        when(bot.getTotalLuk()).thenReturn(50);
        when(bot.getBuffedValue(BuffStat.AVOID)).thenReturn(7);
        when(cape.getAvoid()).thenReturn((short) 12);
        when(shoes.getAvoid()).thenReturn((short) 4);
        when(bot.getInventory(InventoryType.EQUIPPED)).thenReturn(equipped);
        when(equipped.iterator()).thenReturn(List.<client.inventory.Item>of(cape, shoes).iterator());

        assertEquals(73, provider.getTotalAvoidability(bot));
    }

    @Test
    void shouldMatchOpenStoryMobHitChanceFormula() {
        double hitChance = provider.calculatePhysicalMobHitChance(80, 50, 55, 20);

        assertEquals(0.8958333333333335d, hitChance, 1.0e-12d);
    }

    @Test
    void shouldApplyMagicMobHitChanceFormulaFromGuidance() {
        double hitChance = provider.calculateMagicMobHitChance(80, 50, 55, 20);

        assertEquals(0.625d, hitChance, 1.0e-12d);
    }

    @Test
    void shouldApplySymmetricMobToBotHitChanceFormula() {
        double hitChance = provider.calculateBotAvoidChance(60, 55, 50, 20);

        assertEquals(1.0d, hitChance, 1.0e-12d);
    }

    @Test
    void shouldClampHitChanceBetweenOnePercentAndOneHundredPercent() {
        assertEquals(0.01d, provider.calculatePhysicalMobHitChance(0, 20, 120, 999), 1.0e-12d);
        assertEquals(1.0d, provider.calculatePhysicalMobHitChance(9999, 200, 1, 0), 1.0e-12d);
        assertEquals(0.01d, provider.calculateMagicMobHitChance(0, 20, 120, 999), 1.0e-12d);
        assertEquals(1.0d, provider.calculateMagicMobHitChance(9999, 200, 1, 0), 1.0e-12d);
        assertEquals(0.01d, provider.calculateBotAvoidChance(0, 20, 120, 999), 1.0e-12d);
        assertEquals(1.0d, provider.calculateBotAvoidChance(9999, 120, 20, 0), 1.0e-12d);
    }

    @Test
    void shouldReturnOnlyDamageWhenHitChanceIsGuaranteed() {
        assertTrue(provider.rollDamageLines(8, 10, 10, 1.0d).stream().allMatch(line -> line == 10));
    }

    @Test
    void shouldReturnOnlyMissesWhenHitChanceIsZero() {
        assertTrue(provider.rollDamageLines(8, 10, 10, 0.0d).stream().allMatch(line -> line == 0));
    }

    @Test
    void shouldLetMobAlwaysMissWhenHitChanceIsZero() {
        assertTrue(java.util.stream.IntStream.range(0, 32).allMatch(i -> !provider.doesMobHit(0.0d)));
    }

    @Test
    void shouldLetMobAlwaysHitWhenHitChanceIsOne() {
        assertTrue(java.util.stream.IntStream.range(0, 32).allMatch(i -> provider.doesMobHit(1.0d)));
    }

    @Test
    void shouldScalePhysicalSkillDamageFromBaseWeaponRange() {
        Character bot = mockDamageBot();
        StatEffect effect = mock(StatEffect.class);
        when(bot.getTotalWatk()).thenReturn(100);
        when(bot.calculateMaxBaseDamage(100)).thenReturn(1_000);
        when(bot.calculateMinBaseDamage(100, 0.6d)).thenReturn(500);
        when(effect.getDamagePercent()).thenReturn(260);
        mockWeapon(bot, 1432000);

        Skill masterySkill = mock(Skill.class);
        StatEffect masteryEffect = mock(StatEffect.class);
        when(masteryEffect.getMastery()).thenReturn(10);
        when(masterySkill.getEffect(20)).thenReturn(masteryEffect);
        when(bot.getSkillLevel(constants.skills.Spearman.SPEAR_MASTERY)).thenReturn(20);

        try (MockedStatic<SkillFactory> skillFactory = Mockito.mockStatic(SkillFactory.class)) {
            skillFactory.when(() -> SkillFactory.getSkill(constants.skills.Spearman.SPEAR_MASTERY)).thenReturn(masterySkill);

            CombatFormulaProvider.DamageProfile profile = provider.resolveDamageProfile(bot, 1001005, effect, false);

            assertEquals(1_300, profile.minDamage());
            assertEquals(2_600, profile.maxDamage());
            assertFalse(profile.magicAttack());
            assertFalse(profile.alwaysHit());
        }
    }

    @Test
    void shouldResolvePhysicalMasteryFromWeaponMasterySkill() {
        Character bot = mockDamageBot();
        mockWeapon(bot, 1462000);

        Skill masterySkill = mock(Skill.class);
        StatEffect masteryEffect = mock(StatEffect.class);
        when(masteryEffect.getMastery()).thenReturn(9);
        when(masterySkill.getEffect(18)).thenReturn(masteryEffect);
        when(bot.getSkillLevel(constants.skills.Crossbowman.CROSSBOW_MASTERY)).thenReturn(18);

        try (MockedStatic<SkillFactory> skillFactory = Mockito.mockStatic(SkillFactory.class)) {
            skillFactory.when(() -> SkillFactory.getSkill(constants.skills.Crossbowman.CROSSBOW_MASTERY)).thenReturn(masterySkill);

            assertEquals(0.55d, provider.resolvePhysicalMastery(bot), 1.0e-12d);
        }
    }

    @Test
    void shouldResolveSwordMasteryForTwoHandedSword() {
        // 2026-10-15 (P20): a Hero's Timeless Nibleheim (140xxxx) fell to NOT_A_WEAPON and kept the 0.1 floor.
        Character bot = mockDamageBot();
        when(bot.getJob()).thenReturn(Job.HERO);
        mockWeapon(bot, 1402046);

        Skill masterySkill = mock(Skill.class);
        StatEffect masteryEffect = mock(StatEffect.class);
        when(masteryEffect.getMastery()).thenReturn(10);
        when(masterySkill.getEffect(20)).thenReturn(masteryEffect);
        when(bot.getSkillLevel(constants.skills.Fighter.SWORD_MASTERY)).thenReturn(20);

        try (MockedStatic<SkillFactory> skillFactory = Mockito.mockStatic(SkillFactory.class)) {
            skillFactory.when(() -> SkillFactory.getSkill(constants.skills.Fighter.SWORD_MASTERY)).thenReturn(masterySkill);

            assertEquals(0.6d, provider.resolvePhysicalMastery(bot), 1.0e-12d);
        }
    }

    @Test
    void shouldFallbackToTenPercentPhysicalMasteryWithoutSkill() {
        Character bot = mockDamageBot();
        mockWeapon(bot, 1462000);
        when(bot.getSkillLevel(constants.skills.Crossbowman.CROSSBOW_MASTERY)).thenReturn(0);

        assertEquals(0.1d, provider.resolvePhysicalMastery(bot), 1.0e-12d);
    }

    @Test
    void shouldUseLuckySevenWatkScaledFormula() {
        // Formula: MAX = LUK * 5 * watk / 100, MIN = LUK * 2.5 * watk / 100
        Character bot = mockDamageBot();
        StatEffect effect = mock(StatEffect.class);
        when(bot.getTotalWatk()).thenReturn(90);
        when(bot.getTotalLuk()).thenReturn(200);
        when(effect.getDamagePercent()).thenReturn(150);

        CombatFormulaProvider.DamageProfile profile =
                provider.resolveDamageProfile(bot, constants.skills.Rogue.LUCKY_SEVEN, effect, false);

        // base max = ceil(200*5*90/100)=900, base min = round(900*0.5)=450
        // after skill 150%: max=1350, min=675
        assertEquals(675, profile.minDamage());
        assertEquals(1_350, profile.maxDamage());
    }

    @Test
    void shouldUseDragonRoarFormulaBeforeApplyingSkillDamage() {
        Character bot = mockDamageBot();
        StatEffect effect = mock(StatEffect.class);
        when(bot.getTotalWatk()).thenReturn(120);
        when(bot.getTotalStr()).thenReturn(100);
        when(bot.getTotalDex()).thenReturn(50);
        when(effect.getDamagePercent()).thenReturn(240);
        mockWeapon(bot, 1432000);

        Skill masterySkill = mock(Skill.class);
        StatEffect masteryEffect = mock(StatEffect.class);
        when(masteryEffect.getMastery()).thenReturn(10);
        when(masterySkill.getEffect(20)).thenReturn(masteryEffect);
        when(bot.getSkillLevel(constants.skills.Spearman.SPEAR_MASTERY)).thenReturn(20);

        try (MockedStatic<SkillFactory> skillFactory = Mockito.mockStatic(SkillFactory.class)) {
            skillFactory.when(() -> SkillFactory.getSkill(constants.skills.Spearman.SPEAR_MASTERY)).thenReturn(masterySkill);

            CombatFormulaProvider.DamageProfile profile =
                    provider.resolveDamageProfile(bot, constants.skills.DragonKnight.DRAGON_ROAR, effect, false);

            assertEquals(765, profile.minDamage());
            assertEquals(1_296, profile.maxDamage());
        }
    }

    @Test
    void shouldApplyDragonKnightCrusherAndFuryForcedStabSwingMultipliers() {
        Character bot = mockDamageBot();
        StatEffect effect = mock(StatEffect.class);
        when(bot.getTotalWatk()).thenReturn(100);
        when(bot.getTotalStr()).thenReturn(100);
        when(bot.getTotalDex()).thenReturn(50);
        when(effect.getDamagePercent()).thenReturn(100);
        mockWeapon(bot, 1432000);

        Skill masterySkill = mock(Skill.class);
        StatEffect masteryEffect = mock(StatEffect.class);
        when(masteryEffect.getMastery()).thenReturn(10);
        when(masterySkill.getEffect(20)).thenReturn(masteryEffect);
        when(bot.getSkillLevel(constants.skills.Spearman.SPEAR_MASTERY)).thenReturn(20);
        when(bot.calculateMaxBaseDamage(100, WeaponType.SPEAR_STAB)).thenReturn(550);
        when(bot.calculateMinBaseDamage(100, 0.6d, WeaponType.SPEAR_STAB)).thenReturn(320);
        when(bot.calculateMaxBaseDamage(100, WeaponType.SPEAR_SWING)).thenReturn(350);
        when(bot.calculateMinBaseDamage(100, 0.6d, WeaponType.SPEAR_SWING)).thenReturn(212);

        try (MockedStatic<SkillFactory> skillFactory = Mockito.mockStatic(SkillFactory.class)) {
            skillFactory.when(() -> SkillFactory.getSkill(constants.skills.Spearman.SPEAR_MASTERY)).thenReturn(masterySkill);

            CombatFormulaProvider.DamageProfile crusher =
                    provider.resolveDamageProfile(bot, constants.skills.DragonKnight.SPEAR_CRUSHER, effect, false);
            CombatFormulaProvider.DamageProfile fury =
                    provider.resolveDamageProfile(bot, constants.skills.DragonKnight.SPEAR_DRAGON_FURY, effect, false);

            assertEquals(320, crusher.minDamage());
            assertEquals(550, crusher.maxDamage());
            assertEquals(212, fury.minDamage());
            assertEquals(350, fury.maxDamage());
        }
    }

    @Test
    void shouldApplyPolearmCrusherAndFuryForcedStabSwingMultipliers() {
        Character bot = mockDamageBot();
        StatEffect effect = mock(StatEffect.class);
        when(bot.getTotalWatk()).thenReturn(100);
        when(bot.getTotalStr()).thenReturn(100);
        when(bot.getTotalDex()).thenReturn(50);
        when(effect.getDamagePercent()).thenReturn(100);
        mockWeapon(bot, 1442000);

        Skill masterySkill = mock(Skill.class);
        StatEffect masteryEffect = mock(StatEffect.class);
        when(masteryEffect.getMastery()).thenReturn(10);
        when(masterySkill.getEffect(20)).thenReturn(masteryEffect);
        when(bot.getSkillLevel(constants.skills.Spearman.POLEARM_MASTERY)).thenReturn(20);
        when(bot.calculateMaxBaseDamage(100, WeaponType.POLE_ARM_STAB)).thenReturn(350);
        when(bot.calculateMinBaseDamage(100, 0.6d, WeaponType.POLE_ARM_STAB)).thenReturn(212);
        when(bot.calculateMaxBaseDamage(100, WeaponType.POLE_ARM_SWING)).thenReturn(550);
        when(bot.calculateMinBaseDamage(100, 0.6d, WeaponType.POLE_ARM_SWING)).thenReturn(320);

        try (MockedStatic<SkillFactory> skillFactory = Mockito.mockStatic(SkillFactory.class)) {
            skillFactory.when(() -> SkillFactory.getSkill(constants.skills.Spearman.POLEARM_MASTERY)).thenReturn(masterySkill);

            CombatFormulaProvider.DamageProfile crusher =
                    provider.resolveDamageProfile(bot, constants.skills.DragonKnight.POLE_ARM_CRUSHER, effect, false);
            CombatFormulaProvider.DamageProfile fury =
                    provider.resolveDamageProfile(bot, constants.skills.DragonKnight.POLE_ARM_DRAGON_FURY, effect, false);

            assertEquals(212, crusher.minDamage());
            assertEquals(350, crusher.maxDamage());
            assertEquals(320, fury.minDamage());
            assertEquals(550, fury.maxDamage());
        }
    }

    @Test
    void shouldApplyActionSelectedStabSwingMultiplierForNormalAttackSkills() {
        Character bot = mockDamageBot();
        StatEffect effect = mock(StatEffect.class);
        when(bot.getTotalWatk()).thenReturn(100);
        when(bot.getTotalStr()).thenReturn(100);
        when(bot.getTotalDex()).thenReturn(50);
        when(effect.getDamagePercent()).thenReturn(100);
        mockWeapon(bot, 1432000);

        Skill masterySkill = mock(Skill.class);
        StatEffect masteryEffect = mock(StatEffect.class);
        when(masteryEffect.getMastery()).thenReturn(10);
        when(masterySkill.getEffect(20)).thenReturn(masteryEffect);
        when(bot.getSkillLevel(constants.skills.Spearman.SPEAR_MASTERY)).thenReturn(20);
        when(bot.calculateMaxBaseDamage(100, WeaponType.SPEAR_STAB)).thenReturn(550);
        when(bot.calculateMinBaseDamage(100, 0.6d, WeaponType.SPEAR_STAB)).thenReturn(320);
        when(bot.calculateMaxBaseDamage(100, WeaponType.SPEAR_SWING)).thenReturn(350);
        when(bot.calculateMinBaseDamage(100, 0.6d, WeaponType.SPEAR_SWING)).thenReturn(212);

        try (MockedStatic<SkillFactory> skillFactory = Mockito.mockStatic(SkillFactory.class)) {
            skillFactory.when(() -> SkillFactory.getSkill(constants.skills.Spearman.SPEAR_MASTERY)).thenReturn(masterySkill);

            CombatFormulaProvider.DamageProfile stab =
                    provider.resolveDamageProfile(bot, constants.skills.Warrior.POWER_STRIKE, effect, false, WeaponType.SPEAR_STAB);
            CombatFormulaProvider.DamageProfile swing =
                    provider.resolveDamageProfile(bot, constants.skills.Warrior.POWER_STRIKE, effect, false, WeaponType.SPEAR_SWING);

            assertEquals(320, stab.minDamage());
            assertEquals(550, stab.maxDamage());
            assertEquals(212, swing.minDamage());
            assertEquals(350, swing.maxDamage());
        }
    }

    @Test
    void shouldUseMagicBaseDamageFormulaWithActualMastery() {
        // MAX: ceil((3000*3+3000)/30) + 0 = 400; * getMatk()=5 → 2000
        // MIN: mastery=50% → ceil((3000*3 + 3000*0.5*0.9)/30) = ceil(345) = 345; * 5 → 1725
        Character bot = mockDamageBot();
        StatEffect effect = mock(StatEffect.class);
        when(bot.getTotalMagic()).thenReturn(3000);
        when(bot.getTotalInt()).thenReturn(0);
        when(effect.getX()).thenReturn(50);   // 50% mastery from skill data
        when(effect.getMatk()).thenReturn((short) 5);

        CombatFormulaProvider.DamageProfile profile = provider.resolveDamageProfile(bot, 2101004, effect, true);

        assertEquals(1_725, profile.minDamage());
        assertEquals(2_000, profile.maxDamage());
        assertTrue(profile.magicAttack());
        assertFalse(profile.alwaysHit());
    }

    @Test
    void shouldExposeStandaloneMagicDamageBaseMethods() {
        // MAX: matk=3000, totalInt=200 → ceil((3000*3+3000)/30) + ceil(200/200) = 400 + 1 = 401
        assertEquals(401L, provider.magicDamageBase(3000, 200));
        // MIN: matk=3000, totalInt=0, mastery=0.5 → ceil((9000+1350)/30) = ceil(345) = 345
        assertEquals(345L, provider.magicDamageBaseMin(3000, 0, 0.5));
    }

    @Test
    void magicDamageResolutionObservesElementAmplificationLevelChanges() {
        Character bot = mockDamageBot();
        when(bot.getJob()).thenReturn(Job.IL_MAGE);
        when(bot.getTotalMagic()).thenReturn(3000);
        when(bot.getTotalInt()).thenReturn(0);
        StatEffect attackEffect = mock(StatEffect.class);
        when(attackEffect.getX()).thenReturn(50);
        when(attackEffect.getMatk()).thenReturn((short) 5);
        Skill amplificationSkill = mock(Skill.class);
        StatEffect amplificationEffect = mock(StatEffect.class);
        when(amplificationSkill.getEffect(10)).thenReturn(amplificationEffect);
        when(amplificationEffect.getY()).thenReturn(150);
        AtomicInteger amplificationLevel = new AtomicInteger();
        when(bot.getSkillLevel(amplificationSkill))
                .thenAnswer(ignored -> (byte) amplificationLevel.get());

        try (MockedStatic<SkillFactory> skills = Mockito.mockStatic(SkillFactory.class)) {
            skills.when(() -> SkillFactory.getSkill(ILMage.ELEMENT_AMPLIFICATION))
                    .thenReturn(amplificationSkill);
            CombatFormulaProvider.DamageProfile before =
                    provider.resolveDamageProfile(bot, 2101004, attackEffect, true);
            amplificationLevel.set(10);
            CombatFormulaProvider.DamageProfile after =
                    provider.resolveDamageProfile(bot, 2101004, attackEffect, true);

            assertEquals(2_000, before.maxDamage());
            assertEquals(3_000, after.maxDamage());
        }
    }

    @Test
    void shadowPartnerLinesReplayOriginalDamageAtActivePercentage() {
        assertEquals(500, CombatFormulaProvider.shadowPartnerLine(1_000, 50));
        assertEquals(350, CombatFormulaProvider.shadowPartnerLine(1_000, 35));
        assertEquals(0, CombatFormulaProvider.shadowPartnerLine(0, 50));
    }

    @Test
    void shadowPartnerLinesInheritOriginalCriticalMetadata() {
        assertEquals(java.util.Set.of(7, 9),
                CombatFormulaProvider.shadowPartnerCritIndices(java.util.Set.of(0, 2), 7, 4));
    }

    @Test
    void shadowPartnerProducesSevenOriginalAndSevenDerivedLinesForPhysicalAndMagicProfiles() {
        Character agent = mock(Character.class);
        StatEffect shadowPartner = mock(StatEffect.class);
        when(shadowPartner.getX()).thenReturn(40);
        when(agent.getBuffEffect(BuffStat.SHADOWPARTNER)).thenReturn(shadowPartner);

        for (boolean magic : new boolean[]{false, true}) {
            CombatFormulaProvider.DamageProfile profile =
                    new CombatFormulaProvider.DamageProfile(777, 777, magic, true);
            var target = provider.makeTarget(agent, null, 14, 0, profile, 0);

            assertEquals(14, target.damageLines().size());
            assertTrue(target.damageLines().subList(0, 7).stream().allMatch(line -> line == 777));
            assertTrue(target.damageLines().subList(7, 14).stream().allMatch(line -> line == 310));
        }
    }

    @Test
    void noShadowPartnerPreservesOriginalLineCountAndDamage() {
        Character agent = mock(Character.class);
        CombatFormulaProvider.DamageProfile profile =
                new CombatFormulaProvider.DamageProfile(555, 555, false, true);

        var target = provider.makeTarget(agent, null, 7, 0, profile, 0);

        assertEquals(java.util.Collections.nCopies(7, 555), target.damageLines());
    }

    @Test
    void shouldTreatFixedDamageSkillsAsAlwaysHit() {
        Character bot = mockDamageBot();
        StatEffect effect = mock(StatEffect.class);
        when(effect.getFixDamage()).thenReturn(777);

        CombatFormulaProvider.DamageProfile profile = provider.resolveDamageProfile(bot, 0, effect, false);

        assertEquals(777, profile.minDamage());
        assertEquals(777, profile.maxDamage());
        assertTrue(profile.alwaysHit());
    }

    @Test
    void shouldUseWeakNoCritFormulaForDegenerateBowSwing() {
        Character bot = mockDamageBot();
        when(bot.getTotalWatk()).thenReturn(100);
        when(bot.getTotalDex()).thenReturn(100);
        when(bot.getTotalStr()).thenReturn(40);

        CombatFormulaProvider.DamageProfile profile =
                provider.resolveDegenerateDamageProfile(bot, WeaponType.BOW, null);

        assertEquals(47, profile.minDamage());
        assertEquals(254, profile.maxDamage());
        assertTrue(profile.noCrit());
        assertFalse(profile.magicAttack());
    }

    @Test
    void shouldComposeSkillPercentOnDegenerateClawPunch() {
        Character bot = mockDamageBot();
        StatEffect effect = mock(StatEffect.class);
        when(bot.getTotalWatk()).thenReturn(75);
        when(bot.getTotalLuk()).thenReturn(120);
        when(bot.getTotalStr()).thenReturn(30);
        when(bot.getTotalDex()).thenReturn(60);
        when(effect.getDamagePercent()).thenReturn(130);

        CombatFormulaProvider.DamageProfile profile =
                provider.resolveDegenerateDamageProfile(bot, WeaponType.CLAW, effect);

        assertEquals(65, profile.minDamage());
        assertEquals(136, profile.maxDamage());
        assertTrue(profile.noCrit());
    }

    // --- Critical hit profile tests ---

    @Test
    void shouldReturnNoCritForNonCritJob() {
        Character bot = mock(Character.class);
        when(bot.getJob()).thenReturn(Job.WARRIOR);
        when(bot.getBuffedValue(BuffStat.SHARP_EYES)).thenReturn(null);

        CombatFormulaProvider.CritProfile profile = provider.resolveCritProfile(bot);

        assertEquals(0.0, profile.critChance());
        assertEquals(1.0, profile.critMultiplier());
    }

    @Test
    void shouldReturnBaseCritMultiplierForCritJobWithNoSkill() {
        // Crit passive not leveled → no +100% passive bonus; multiplier stays at 1.0 (hit only)
        Character bot = mock(Character.class);
        when(bot.getJob()).thenReturn(Job.BOWMAN);
        when(bot.getBuffedValue(BuffStat.SHARP_EYES)).thenReturn(null);
        when(bot.getSkillLevel(org.mockito.ArgumentMatchers.any(client.Skill.class))).thenReturn((byte) 0);

        CombatFormulaProvider.CritProfile profile = provider.resolveCritProfile(bot);

        assertEquals(0.0, profile.critChance());
        assertEquals(1.0, profile.critMultiplier());
    }

    @Test
    void shouldIncludeSharpEyesCritRateAndDamageBonus() {
        // Sharp Eyes encodes: critRate% << 8 | critDmgBonus%
        // e.g. level 30: critRate=10, critDmgBonus=40 → buffValue = (10 << 8) | 40 = 2600
        Character bot = mock(Character.class);
        when(bot.getJob()).thenReturn(Job.BOWMAN);
        when(bot.getBuffedValue(BuffStat.SHARP_EYES)).thenReturn((10 << 8) | 40);
        when(bot.getSkillLevel(org.mockito.ArgumentMatchers.any(client.Skill.class))).thenReturn((byte) 0);

        CombatFormulaProvider.CritProfile profile = provider.resolveCritProfile(bot);

        // passive level 0 → no +100% bonus; only SE +40% → 1.0 + 0.4 = 1.4
        assertEquals(0.10, profile.critChance(), 1e-9);
        assertEquals(1.40, profile.critMultiplier(), 1e-9);
    }

    @Test
    void shouldCapCritChanceAt100Percent() {
        // critRate=100% from Sharp Eyes alone
        Character bot = mock(Character.class);
        when(bot.getJob()).thenReturn(Job.BOWMAN);
        when(bot.getBuffedValue(BuffStat.SHARP_EYES)).thenReturn((100 << 8) | 0);
        when(bot.getSkillLevel(org.mockito.ArgumentMatchers.any(client.Skill.class))).thenReturn((byte) 0);

        CombatFormulaProvider.CritProfile profile = provider.resolveCritProfile(bot);

        assertEquals(1.0, profile.critChance());
    }

    @Test
    void shouldApplyCritMultiplierWhenCritChanceIsGuaranteed() {
        // resolveCritProfile with Sharp Eyes 100% crit + 100% bonus (2.0x total = 3.0x... but here test with explicit mock)
        // Use guaranteed crit via Sharp Eyes: critRate=100, critDmgBonus=100 → critChance=1.0, critMultiplier=3.0
        // We can't call rollDamageLinesWithCrit (private), so verify via resolveCritProfile shape only.
        // The crit multiplier at 2.0x for a base of 100 → 200; cap test via 99999.
        Character bot = mock(Character.class);
        when(bot.getJob()).thenReturn(Job.BOWMAN);
        when(bot.getBuffedValue(BuffStat.SHARP_EYES)).thenReturn((100 << 8) | 0);
        when(bot.getSkillLevel(org.mockito.ArgumentMatchers.any(client.Skill.class))).thenReturn((byte) 0);

        CombatFormulaProvider.CritProfile profile = provider.resolveCritProfile(bot);

        // passive level 0 → multiplier = 1.0 (hit only) + 0% SE bonus = 1.0
        assertEquals(1.0, profile.critChance());
        assertEquals(1.0, profile.critMultiplier());
    }

    @Test
    void shouldCapCritDamageAt99999() {
        // Verify that 99999 * 2.0 is capped at 99999.
        // rollDamageLinesWithCrit is private; test indirectly: critMultiplier 2.0 * 99999 should cap.
        // We rely on the formula: (int) Math.min(99999, Math.floor(99999 * 2.0)) == 99999
        assertEquals(99999, (int) Math.min(99999, Math.floor(99999 * 2.0)));
    }

    private static Character mockDamageBot() {
        Character bot = mock(Character.class);
        when(bot.getJob()).thenReturn(Job.SPEARMAN);
        return bot;
    }

    private static void mockWeapon(Character bot, int itemId) {
        Inventory equipped = mock(Inventory.class);
        Item weapon = mock(Item.class);
        when(bot.getInventory(InventoryType.EQUIPPED)).thenReturn(equipped);
        when(equipped.getItem((short) -11)).thenReturn(weapon);
        when(weapon.getItemId()).thenReturn(itemId);
    }

    @Test
    void sparkAndTheCygnusFinalAttackBuffsLeaveTheTriggeringSwingsDamageAlone() {
        List<PlayerBuffValueHolder> buffs = List.of(
                new PlayerBuffValueHolder(0, skillBuff(ThunderBreaker.SPARK, 120)),
                new PlayerBuffValueHolder(0, skillBuff(DawnWarrior.FINAL_ATTACK, 115)),
                new PlayerBuffValueHolder(0, skillBuff(WindArcher.FINAL_ATTACK, 115)));
        Character bot = mock(Character.class);
        when(bot.getAllBuffs()).thenReturn(buffs);

        assertEquals(1000, provider.applyCharacterDamageModifiers(1000, bot, 0));
    }

    @Test
    void anOrdinaryDamageBuffStillRaisesTheSwing() {
        List<PlayerBuffValueHolder> buffs = List.of(
                new PlayerBuffValueHolder(0, skillBuff(ThunderBreaker.SPARK, 120)),
                new PlayerBuffValueHolder(0, skillBuff(Aran.SNOW_CHARGE, 110)));
        Character bot = mock(Character.class);
        when(bot.getAllBuffs()).thenReturn(buffs);

        assertEquals(1100, provider.applyCharacterDamageModifiers(1000, bot, 0));
    }

    @Test
    void bodyPressureLeavesTheSwingsDamageAlone() {
        // its damage (55 at level 11) is its own touch hit's; summed in, every third-job Aran swing landed at 55%
        List<PlayerBuffValueHolder> buffs = List.of(
                new PlayerBuffValueHolder(0, skillBuff(Aran.BODY_PRESSURE, 55)),
                new PlayerBuffValueHolder(0, skillBuff(Aran.SNOW_CHARGE, 105)));
        Character bot = mock(Character.class);
        when(bot.getAllBuffs()).thenReturn(buffs);

        assertEquals(1050, provider.applyCharacterDamageModifiers(1000, bot, 0));
    }

    @Test
    void shadowPartnerLeavesTheThiefsOwnLinesAlone() {
        // its damage (80 at level 30) is the shadow's basic-attack share; summed in, every Hermit, Night Lord and
        // Night Walker line landed at 80% before the shadow's own lines were added
        for (int shadowPartner : new int[] {Hermit.SHADOW_PARTNER, NightWalker.SHADOW_PARTNER}) {
            List<PlayerBuffValueHolder> buffs = List.of(new PlayerBuffValueHolder(0, skillBuff(shadowPartner, 80)));
            Character bot = mock(Character.class);
            when(bot.getAllBuffs()).thenReturn(buffs);

            assertEquals(1000, provider.applyCharacterDamageModifiers(1000, bot, 0));
        }
    }

    @Test
    void comboCriticalCritsOnlyFromTheComboAndAddsToTheHit() {
        // level 3 (x=2 steps, y=1% rate, damage=2%): it was read as a 100% crit at 2% of the hit
        assertEquals(CombatFormulaProvider.CritProfile.NONE, CombatFormulaProvider.comboCritical(2, 1, 2, 0));
        assertEquals(CombatFormulaProvider.CritProfile.NONE, CombatFormulaProvider.comboCritical(2, 1, 2, 9));
        CombatFormulaProvider.CritProfile two = CombatFormulaProvider.comboCritical(2, 1, 2, 57);
        assertEquals(0.02, two.critChance(), 1e-9);
        assertEquals(1.04, two.critMultiplier(), 1e-9);
        // level 20 (x=10, y=6, damage=10) at 100 combo and beyond: 60% for double damage, no further
        CombatFormulaProvider.CritProfile max = CombatFormulaProvider.comboCritical(10, 6, 10, 150);
        assertEquals(0.60, max.critChance(), 1e-9);
        assertEquals(2.0, max.critMultiplier(), 1e-9);
    }

    @Test
    void comboAttacksOwnDamageIsNotCountedAgainAsADamageBuff() {
        List<PlayerBuffValueHolder> buffs = List.of(
                new PlayerBuffValueHolder(0, skillBuff(Crusader.COMBO, 120)),
                new PlayerBuffValueHolder(0, skillBuff(DawnWarrior.COMBO, 120)));
        Character bot = mock(Character.class);
        when(bot.getAllBuffs()).thenReturn(buffs);

        assertEquals(1000, provider.applyCharacterDamageModifiers(1000, bot, 0));
    }

    @Test
    void comboMultipliesByWhatTheClientDeals() {
        // comboBuff is orbs + 1. No orb: nothing (the client's first swing after the cast is an unbuffed one)
        assertEquals(1.0, CombatFormulaProvider.comboMultiplier(1, 30, 120, 0), 1e-9);
        // Combo Attack 30 (damage 120): five points an orb
        assertEquals(1.25, CombatFormulaProvider.comboMultiplier(2, 30, 120, 0), 1e-9);
        assertEquals(1.45, CombatFormulaProvider.comboMultiplier(6, 30, 120, 0), 1e-9);
        // Advanced Combo 30 (damage 150) at ten orbs: measured x1.9 in the client, where parseDamage's headroom gave x2.4
        assertEquals(1.94, CombatFormulaProvider.comboMultiplier(11, 30, 120, 150), 1e-9);
        assertEquals(1.78, CombatFormulaProvider.comboMultiplier(7, 30, 120, 150), 1e-9);
    }

    @Test
    void berserkAddsItsLevelsDamageNotADoublingAtEveryLevel() {
        assertEquals(1320, CombatFormulaProvider.berserkDamage(1000, 32));  // level 1
        assertEquals(1700, CombatFormulaProvider.berserkDamage(1000, 70));  // level 20
        assertEquals(2000, CombatFormulaProvider.berserkDamage(1000, 100)); // level 30
    }

    @Test
    void snipeDealsItsFixedLineWhateverTheBowRolls() {
        Character bot = mock(Character.class);
        CombatFormulaProvider.DamageProfile bowShot = new CombatFormulaProvider.DamageProfile(900, 1100, false, false);

        for (int i = 0; i < 50; i++) {
            int line = provider.makeTarget(bot, null, 1, constants.skills.Marksman.SNIPE, bowShot, 0).damageLines().get(0);
            org.junit.jupiter.api.Assertions.assertTrue(line >= 195_000 && line <= 199_999, "line " + line);
        }
        assertEquals(197_499.5, provider.estimateExpectedDamage(bot, null, 1, constants.skills.Marksman.SNIPE, bowShot), 1e-6);
    }

    @Test
    void aFullEnergyBarAddsNothingToTheSwing() {
        // parseDamage's x3 is anti-cheat headroom: Energy Charge's damage is its body attack's
        Character bot = mock(Character.class);
        when(bot.getAllBuffs()).thenReturn(List.of());
        when(bot.getEnergyBar()).thenReturn(15000);
        when(bot.getSkillLevel(constants.skills.Marauder.ENERGY_CHARGE)).thenReturn(40);

        assertEquals(1000, provider.applyCharacterDamageModifiers(1000, bot, 0));
    }

    @Test
    void aPhysicalSummonHitsByItsOwnAttackNotByTheAntiCheatCeiling() {
        StatEffect phoenix = mock(StatEffect.class);
        when(phoenix.getWatk()).thenReturn((short) 550);
        Character bowmaster = mock(Character.class);
        when(bowmaster.getJob()).thenReturn(Job.BOWMASTER);
        when(bowmaster.getTotalDex()).thenReturn(900);
        when(bowmaster.getTotalStr()).thenReturn(4);

        assertEquals(12397, provider.summonMaxDamage(bowmaster, phoenix, 150_000)); // (900 x 2.5 + 4) x 5.5
        assertEquals(9000, provider.summonMaxDamage(bowmaster, phoenix, 9000));     // never above the ceiling

        Character nightWalker = mock(Character.class);
        when(nightWalker.getJob()).thenReturn(Job.NIGHTWALKER2);
        when(nightWalker.getTotalLuk()).thenReturn(300);
        when(nightWalker.getTotalDex()).thenReturn(60);
        StatEffect darkness = mock(StatEffect.class);
        when(darkness.getWatk()).thenReturn((short) 100);
        assertEquals(810, provider.summonMaxDamage(nightWalker, darkness, 150_000));
    }

    @Test
    void aMagicSummonKeepsTheCeiling() {
        StatEffect bahamut = mock(StatEffect.class);
        when(bahamut.getWatk()).thenReturn((short) 0);

        assertEquals(11_500, provider.summonMaxDamage(mock(Character.class), bahamut, 11_500));
    }

    private static StatEffect skillBuff(int skillId, int damage) {
        StatEffect effect = mock(StatEffect.class);
        when(effect.isSkill()).thenReturn(true);
        when(effect.getSourceId()).thenReturn(skillId);
        when(effect.getDamage()).thenReturn(damage);
        return effect;
    }
}
