package cn.autoforged.colorful_delight_1791606760.effect;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import cn.autoforged.colorful_delight_1791606760.ColorfulDelight;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.CriticalHitEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 「星光之影」的事件实现（星辰水 / 附魔星辰水共有，效果最高 I 级）。
 *
 * <p>各条效果按原版效果等级（amplifier + 1）计算，各自封顶：</p>
 * <table>
 *   <tr><th>条件</th><th>效果</th><th>上限</th></tr>
 *   <tr><td>幸运</td><td>造成最终伤害 +2%/级；受到最终伤害 −4%/级</td><td>+50% / −30%</td></tr>
 *   <tr><td>夜视</td><td>生命上限 +6%/级；受到治疗 +4%/级</td><td>+24% / +16%</td></tr>
 *   <tr><td>海豚的恩惠</td><td>攻击力 +6%/级；暴击伤害 +8%/级</td><td>+24% / +32%</td></tr>
 *   <tr><td>水下呼吸</td><td>魔法伤害 +6%/级；额外伤害 +4%/级</td><td>+24% / +16%</td></tr>
 *   <tr><td>村庄英雄</td><td>命中时额外造成生命值上限 6%/级 的额外伤害（生命值上限最多按 1200 点记录）</td><td>24%</td></tr>
 * </table>
 *
 * <p>伤害通道约定：</p>
 * <ul>
 *   <li><b>反伤</b>：在 {@code LivingHurtEvent}（优先级 {@link EventPriority#HIGHEST}）读取本次受击的
 *       原始伤害（= 攻击方造成的伤害，尚未经过护甲与任何其他效果），取其 16%；延迟到下一个服务端
 *       tick 以自定义伤害类型 {@code starlight_reflection} 结算，不受任何效果增幅/减免；</li>
 *   <li><b>最终伤害</b>：在 {@code LivingDamageEvent}（护甲/附魔减伤之后）对伤害值乘以幸运带来的
 *       增减系数；本模组自建的自定义伤害只豁免反伤；</li>
 *   <li><b>魔法伤害</b>：伤害类型为 {@code minecraft:magic} / {@code minecraft:indirect_magic} 的
 *       伤害段（如霜响的 8% 生命值魔法伤害）按水下呼吸等级放大；</li>
 *   <li><b>额外伤害</b>：村庄英雄触发的独立追加伤害段，使用自定义伤害类型 {@code starlight_extra}，
 *       延迟到下一个服务端 tick 结算；额外伤害只吃水下呼吸的「额外伤害 +4%/级」以及幸运的
 *       「造成最终伤害 +2%/级」，不吃其他任何增幅；本模组其他增伤/减伤效果（星尘、安和、双鸢花、
 *       闪耀之星、霜响）都会跳过这两种自定义伤害类型；</li>
 *   <li><b>暴击伤害</b>：在 {@code CriticalHitEvent} 上放大原版暴击倍率（仅真正的原版暴击）。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = ColorfulDelight.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class StarlightShadowHandler {

    /** 自定义伤害类型：反伤（固定 16%，不参与本模组任何增减伤）。 */
    public static final ResourceKey<DamageType> REFLECTION_TYPE = ResourceKey.create(Registries.DAMAGE_TYPE,
            new ResourceLocation(ColorfulDelight.MOD_ID, "starlight_reflection"));
    /** 自定义伤害类型：村庄英雄触发的额外伤害。 */
    public static final ResourceKey<DamageType> EXTRA_TYPE = ResourceKey.create(Registries.DAMAGE_TYPE,
            new ResourceLocation(ColorfulDelight.MOD_ID, "starlight_extra"));

    // ---------------------------------------------------------------- 数值
    /** 反伤比例：攻击方造成伤害的 16%。 */
    private static final double REFLECT_RATIO = 0.16D;

    /** 幸运：造成最终伤害 +2%/级，封顶 +50%。 */
    private static final double LUCK_DEALT_STEP = 0.02D;
    private static final double LUCK_DEALT_MAX = 0.50D;
    /** 幸运：受到最终伤害 −4%/级，封顶 −30%。 */
    private static final double LUCK_TAKEN_STEP = 0.04D;
    private static final double LUCK_TAKEN_MAX = 0.30D;

    /** 夜视：生命上限 +6%/级，封顶 +24%。 */
    private static final double NIGHT_MAX_HEALTH_STEP = 0.06D;
    private static final double NIGHT_MAX_HEALTH_MAX = 0.24D;
    /** 夜视：受到治疗 +4%/级，封顶 +16%。 */
    private static final double NIGHT_HEAL_STEP = 0.04D;
    private static final double NIGHT_HEAL_MAX = 0.16D;

    /** 海豚的恩惠：攻击力 +6%/级，封顶 +24%。 */
    private static final double DOLPHIN_ATTACK_STEP = 0.06D;
    private static final double DOLPHIN_ATTACK_MAX = 0.24D;
    /** 海豚的恩惠：暴击伤害 +8%/级，封顶 +32%。 */
    private static final double DOLPHIN_CRIT_STEP = 0.08D;
    private static final double DOLPHIN_CRIT_MAX = 0.32D;

    /** 水下呼吸：魔法伤害 +6%/级，封顶 +24%。 */
    private static final double WATER_MAGIC_STEP = 0.06D;
    private static final double WATER_MAGIC_MAX = 0.24D;
    /** 水下呼吸：额外伤害 +4%/级，封顶 +16%。 */
    private static final double WATER_EXTRA_STEP = 0.04D;
    private static final double WATER_EXTRA_MAX = 0.16D;

    /** 村庄英雄：额外伤害 生命值上限 × 6%/级，封顶 24%。 */
    private static final double HERO_STEP = 0.06D;
    private static final double HERO_MAX = 0.24D;
    /** 村庄英雄：参与计算的生命值上限最多按 1200 点记录。 */
    private static final double RECORDED_HEALTH_CAP = 1200.0D;

    /** 生命上限修饰符 UUID（mod 内唯一、跨存档稳定；与星尘/闪耀之星不冲突）。 */
    private static final UUID MAX_HEALTH_UUID = UUID.fromString("3c4d5e6f-7a8b-4c9d-8e0f-1a2b3c4d5e6f");
    /** 攻击力修饰符 UUID。 */
    private static final UUID ATTACK_DAMAGE_UUID = UUID.fromString("5e6f7a8b-9c0d-4e1f-8a2b-3c4d5e6f7a8b");

    /** 待结算的反伤（下一个服务端 tick 顶层执行）。 */
    private static final List<PendingReflection> PENDING_REFLECTIONS = new ArrayList<>();
    /** 待结算的村庄英雄额外伤害。 */
    private static final List<PendingExtra> PENDING_EXTRAS = new ArrayList<>();

    private StarlightShadowHandler() {
    }

    /** 一次待结算的反伤：target = 攻击者（反给谁），reflector = 持有星光之影的受击者。 */
    private record PendingReflection(LivingEntity target, LivingEntity reflector, float amount) {
    }

    /** 一次待结算的额外伤害。 */
    private record PendingExtra(LivingEntity target, DamageSource source, float amount) {
    }

    // ---------------------------------------------------------------- 判定工具

    /** 是否为本模组的自定义伤害类型（反伤 / 额外伤害）；本模组其他增伤/减伤效果应跳过它们。 */
    public static boolean isCustomDamage(DamageSource source) {
        return isReflection(source) || isExtra(source);
    }

    public static boolean isReflection(DamageSource source) {
        return source.is(REFLECTION_TYPE);
    }

    public static boolean isExtra(DamageSource source) {
        return source.is(EXTRA_TYPE);
    }

    /** 是否为魔法伤害段（原版 magic / indirect_magic）。 */
    private static boolean isMagic(DamageSource source) {
        return source.is(DamageTypes.MAGIC) || source.is(DamageTypes.INDIRECT_MAGIC);
    }

    /** 原版效果的「等级」：amplifier + 1；没有该效果时为 0。 */
    private static int effectLevel(LivingEntity entity, MobEffect effect) {
        MobEffectInstance instance = entity.getEffect(effect);
        return instance == null ? 0 : instance.getAmplifier() + 1;
    }

    // ---------------------------------------------------------------- 反伤

    /**
     * 反伤：受击者持有星光之影、且伤害来自一个有实体的生物时，记录「攻击方本次造成的伤害 × 16%」，
     * 下一个服务端 tick 结算给攻击者。
     *
     * <p>用 {@link EventPriority#HIGHEST} 读取其它效果介入前的本次受击伤害；反伤本身以自定义伤害类型
     * 结算，{@link #isCustomDamage} 会在所有本模组效果里跳过它，且数据包标签让它绕过护甲 / 保护附魔 /
     * 抗性提升，因此最终反伤 = 原始伤害 × 16%，不被任何效果增幅或减免。</p>
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingHurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide || !victim.hasEffect(ModMobEffects.STARLIGHT_SHADOW.get())) {
            return;
        }
        DamageSource source = event.getSource();
        if (isCustomDamage(source)) {
            return;
        }
        Entity attackerEntity = source.getEntity();
        if (!(attackerEntity instanceof LivingEntity attacker) || attacker == victim) {
            return;
        }
        float amount = (float) (event.getAmount() * REFLECT_RATIO);
        if (amount > 0.0F) {
            PENDING_REFLECTIONS.add(new PendingReflection(attacker, victim, amount));
        }
    }

    // ---------------------------------------------------------------- 最终伤害 / 魔法伤害 / 村庄英雄额外伤害

    @SubscribeEvent
    public static void onLivingDamage(LivingDamageEvent event) {
        LivingEntity target = event.getEntity();
        if (target.level().isClientSide) {
            return;
        }
        DamageSource source = event.getSource();
        // 反伤不受任何效果增幅/减免（包括下面的幸运增减）
        if (isReflection(source)) {
            return;
        }

        float amount = event.getAmount();

        // 受击者持有星光之影 + 幸运：受到的最终伤害降低
        if (target.hasEffect(ModMobEffects.STARLIGHT_SHADOW.get())) {
            int luck = effectLevel(target, MobEffects.LUCK);
            if (luck > 0) {
                amount *= (float) (1.0D - Math.min(LUCK_TAKEN_MAX, LUCK_TAKEN_STEP * luck));
            }
        }

        Entity attackerEntity = source.getEntity();
        LivingEntity shadowAttacker = attackerEntity instanceof LivingEntity living
                && living != target && living.hasEffect(ModMobEffects.STARLIGHT_SHADOW.get()) ? living : null;

        if (shadowAttacker != null) {
            // 幸运：造成的最终伤害提高
            int luck = effectLevel(shadowAttacker, MobEffects.LUCK);
            if (luck > 0) {
                amount *= (float) (1.0D + Math.min(LUCK_DEALT_MAX, LUCK_DEALT_STEP * luck));
            }
            // 水下呼吸：造成的魔法伤害提高
            if (isMagic(source)) {
                int water = effectLevel(shadowAttacker, MobEffects.WATER_BREATHING);
                if (water > 0) {
                    amount *= (float) (1.0D + Math.min(WATER_MAGIC_MAX, WATER_MAGIC_STEP * water));
                }
            }
        }
        event.setAmount(amount);

        // 村庄英雄：持有者用「非魔法、非自定义伤害」命中时，追加一段额外伤害
        if (shadowAttacker != null && !isCustomDamage(source) && !isMagic(source)) {
            int hero = effectLevel(shadowAttacker, MobEffects.HERO_OF_THE_VILLAGE);
            if (hero > 0) {
                double recordedHealth = Math.min(RECORDED_HEALTH_CAP, shadowAttacker.getMaxHealth());
                double extra = Math.min(HERO_MAX, HERO_STEP * hero) * recordedHealth;
                // 水下呼吸：造成的额外伤害提高
                int water = effectLevel(shadowAttacker, MobEffects.WATER_BREATHING);
                if (water > 0) {
                    extra *= 1.0D + Math.min(WATER_EXTRA_MAX, WATER_EXTRA_STEP * water);
                }
                if (extra > 0.0D) {
                    PENDING_EXTRAS.add(new PendingExtra(target,
                            damageSource(target.level(), EXTRA_TYPE, shadowAttacker), (float) extra));
                }
            }
        }
    }

    // ---------------------------------------------------------------- 暴击伤害（海豚的恩惠）

    @SubscribeEvent
    public static void onCriticalHit(CriticalHitEvent event) {
        if (!event.isVanillaCritical()) {
            return;
        }
        Player player = event.getEntity();
        if (!player.hasEffect(ModMobEffects.STARLIGHT_SHADOW.get())) {
            return;
        }
        int dolphin = effectLevel(player, MobEffects.DOLPHINS_GRACE);
        if (dolphin <= 0) {
            return;
        }
        float factor = (float) (1.0D + Math.min(DOLPHIN_CRIT_MAX, DOLPHIN_CRIT_STEP * dolphin));
        event.setDamageModifier(event.getDamageModifier() * factor);
    }

    // ---------------------------------------------------------------- 受到治疗量（夜视）

    @SubscribeEvent
    public static void onLivingHeal(LivingHealEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide || !entity.hasEffect(ModMobEffects.STARLIGHT_SHADOW.get())) {
            return;
        }
        int night = effectLevel(entity, MobEffects.NIGHT_VISION);
        if (night <= 0) {
            return;
        }
        event.setAmount(event.getAmount() * (float) (1.0D + Math.min(NIGHT_HEAL_MAX, NIGHT_HEAL_STEP * night)));
    }

    // ---------------------------------------------------------------- 延迟结算（反伤 / 额外伤害）

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (!PENDING_REFLECTIONS.isEmpty()) {
            List<PendingReflection> pending = new ArrayList<>(PENDING_REFLECTIONS);
            PENDING_REFLECTIONS.clear();
            for (PendingReflection reflection : pending) {
                LivingEntity target = reflection.target();
                if (target.isRemoved() || target.isDeadOrDying()) {
                    continue;
                }
                // 清掉无敌帧，保证 16% 完整生效（与霜响一致）
                target.invulnerableTime = 0;
                target.hurt(damageSource(target.level(), REFLECTION_TYPE, reflection.reflector()),
                        reflection.amount());
            }
        }
        if (!PENDING_EXTRAS.isEmpty()) {
            List<PendingExtra> pending = new ArrayList<>(PENDING_EXTRAS);
            PENDING_EXTRAS.clear();
            for (PendingExtra extra : pending) {
                LivingEntity target = extra.target();
                if (target.isRemoved() || target.isDeadOrDying()) {
                    continue;
                }
                target.invulnerableTime = 0;
                target.hurt(extra.source(), extra.amount());
            }
        }
    }

    private static DamageSource damageSource(Level level, ResourceKey<DamageType> type, Entity entity) {
        Holder<DamageType> holder = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(type);
        return new DamageSource(holder, entity);
    }

    // ---------------------------------------------------------------- 属性：生命上限（夜视）/ 攻击力（海豚的恩惠）

    /**
     * 每 tick 由 {@link StarlightShadowEffect#applyEffectTick} 调用：按当前夜视 / 海豚的恩惠等级
     * 刷新两个属性修饰符（MULTIPLY_TOTAL），并把当前血量压回新上限。
     */
    static void updateAttributeBonuses(LivingEntity entity) {
        int night = effectLevel(entity, MobEffects.NIGHT_VISION);
        setModifier(entity, Attributes.MAX_HEALTH, MAX_HEALTH_UUID, "starlight_shadow_max_health",
                Math.min(NIGHT_MAX_HEALTH_MAX, NIGHT_MAX_HEALTH_STEP * night));
        int dolphin = effectLevel(entity, MobEffects.DOLPHINS_GRACE);
        setModifier(entity, Attributes.ATTACK_DAMAGE, ATTACK_DAMAGE_UUID, "starlight_shadow_attack_damage",
                Math.min(DOLPHIN_ATTACK_MAX, DOLPHIN_ATTACK_STEP * dolphin));
        clampHealth(entity);
    }

    /** 效果结束时摘掉动态属性修饰符（当前血量压回新上限）。 */
    static void clearAttributeBonuses(LivingEntity entity) {
        removeModifier(entity, Attributes.MAX_HEALTH, MAX_HEALTH_UUID);
        removeModifier(entity, Attributes.ATTACK_DAMAGE, ATTACK_DAMAGE_UUID);
        clampHealth(entity);
    }

    private static void setModifier(LivingEntity entity, Attribute attribute, UUID id, String name, double amount) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        AttributeModifier existing = instance.getModifier(id);
        if (amount <= 0.0D) {
            if (existing != null) {
                instance.removeModifier(id);
            }
            return;
        }
        // 数值没变就不动，避免每 tick 反复增删修饰符
        if (existing != null && existing.getAmount() == amount
                && existing.getOperation() == AttributeModifier.Operation.MULTIPLY_TOTAL) {
            return;
        }
        if (existing != null) {
            instance.removeModifier(id);
        }
        instance.addTransientModifier(new AttributeModifier(id, name, amount,
                AttributeModifier.Operation.MULTIPLY_TOTAL));
    }

    private static void removeModifier(LivingEntity entity, Attribute attribute, UUID id) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance != null) {
            instance.removeModifier(id);
        }
    }

    private static void clampHealth(LivingEntity entity) {
        float max = entity.getMaxHealth();
        if (entity.getHealth() > max) {
            entity.setHealth(max);
        }
    }
}
