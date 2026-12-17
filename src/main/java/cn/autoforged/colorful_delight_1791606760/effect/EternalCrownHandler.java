package cn.autoforged.colorful_delight_1791606760.effect;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import cn.autoforged.colorful_delight_1791606760.ColorfulDelight;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.event.entity.player.CriticalHitEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 「永恒王冠」的事件实现（星辰苹果 / 附魔星辰苹果共有，效果最高 I 级）。
 *
 * <p>数值口径：</p>
 * <ul>
 *   <li><b>获得时强化</b>（每次吃到授予永恒王冠的物品都触发，见 {@link #onMobEffectAdded}）：
 *       对当时身上已有的持续型正面效果（不含永恒王冠自己、不含瞬间效果）做一次
 *       「持续时间 + max(1 秒, 当前时长 × 16%)」「等级 +2」。等级上限：星光之影最高 I 级（封顶），
 *       其他效果（原版 / 其他模组）尝试提高到 amplifier 127（原版效果等级按 byte 同步的上限）。</li>
 *   <li><b>幸运</b>：幸运等级 L ≥ 20 时，每额外 2 点幸运（即每 2 点超过 20），受到的魔法 / 虚空伤害
 *       −2%，最多 −20%（L=22 起生效，L=60 封顶）。</li>
 *   <li><b>生命值</b>：生命值上限 ≥ 160 时，按<b>当前生命值</b>每 30 点使造成的暴击伤害 +16%
 *       （原版暴击），最多 +120%。</li>
 *   <li><b>攻击力</b>：攻击力（{@code Attributes.ATTACK_DAMAGE} 总值）≥ 120 时，每 120 点攻击让
 *       <b>每次攻击</b>削减目标 0.1% 生命值上限（可在 0.02%~0.8% 中自选，这里取 0.1%/120 攻击），
 *       单次封顶 0.8%；削减量按目标当前生命值上限计算，不足 1 点按 1 点扣，目标生命值上限最低保留 1 点。
 *       削减以临时属性修饰符实现，重复命中叠加，持续 10 秒、每次攻击刷新持续时间。</li>
 * </ul>
 *
 * <p>触发条件：攻击力削减与上一轮「额外伤害」一致——持有者用非魔法、非自定义伤害命中时触发；
 * 魔法伤害（如霜响）与星光之影的反伤 / 额外伤害通道不触发，也不吃本效果。</p>
 */
@Mod.EventBusSubscriber(modid = ColorfulDelight.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class EternalCrownHandler {

    // ---------------------------------------------------------------- 获得时强化正面效果
    /** 持续时间增加比例：当前时长的 16%。 */
    private static final double BOOST_DURATION_RATIO = 0.16D;
    /** 持续时间最少加 1 秒（20 tick）。 */
    private static final int BOOST_MIN_TICKS = 20;
    /** 等级 +2。 */
    private static final int BOOST_LEVELS = 2;
    /** 没有明确设计上限的效果可提升到的等级上限（amplifier；原版效果等级按 byte 同步，>127 会溢出成负数）。 */
    private static final int AMPLIFIER_CAP = 127;

    // ---------------------------------------------------------------- 幸运 → 魔法/虚空伤害降低
    private static final int LUCK_THRESHOLD = 20;
    private static final int LUCK_STEP = 2;
    private static final double LUCK_REDUCTION_STEP = 0.02D;
    private static final double LUCK_REDUCTION_MAX = 0.20D;

    // ---------------------------------------------------------------- 生命值上限/当前生命 → 暴击伤害
    private static final float HEALTH_THRESHOLD = 160.0F;
    private static final double CRIT_HEALTH_STEP = 30.0D;
    private static final double CRIT_DAMAGE_STEP = 0.16D;
    private static final double CRIT_DAMAGE_MAX = 1.20D;

    // ---------------------------------------------------------------- 攻击力 → 削减敌方生命值上限
    private static final double ATTACK_THRESHOLD = 120.0D;
    private static final double ATTACK_STEP = 120.0D;
    /** 每 120 点攻击的削减比例：0.1%，单次封顶 0.8%。 */
    private static final double CUT_PERCENT_PER_STEP = 0.001D;
    /** 单次攻击削减比例封顶：0.8%。 */
    private static final double CUT_PERCENT_MAX = 0.008D;
    /** 削减持续时间：10 秒；每次攻击刷新。 */
    private static final long CUT_DURATION_TICKS = 10 * 20L;
    /** 削减量不足 1 点时按 1 点扣。 */
    private static final double MIN_CUT_AMOUNT = 1.0D;
    /** 目标生命值上限的最低保留值。 */
    private static final double MIN_TARGET_MAX_HEALTH = 1.0D;
    /** 生命值上限削减属性修饰符 UUID（mod 内唯一）。 */
    private static final UUID MAX_HEALTH_CUT_UUID = UUID.fromString("7a8b9c0d-1e2f-4a3b-9c4d-5e6f7a8b9c0d");

    /** 正在被永恒王冠削减生命值上限的目标：UUID → 状态。 */
    private static final Map<UUID, HealthCut> HEALTH_CUTS = new HashMap<>();

    private EternalCrownHandler() {
    }

    /** 一次生命值上限削减：目标、累计削减量、到期时间（目标所在世界的 gameTime）。 */
    private record HealthCut(LivingEntity target, double amount, long expireAt) {
    }

    // ---------------------------------------------------------------- 获得永恒王冠：一次性强化现有正面效果

    /**
     * 每当永恒王冠被加到实体身上（吃苹果、指令、其他模组给效果）都会触发；
     * 此时王冠尚未进入 activeEffects（或还是旧实例），所以快照里需要手动排除王冠自己。
     */
    @SubscribeEvent
    public static void onMobEffectAdded(MobEffectEvent.Added event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide) {
            return;
        }
        MobEffectInstance added = event.getEffectInstance();
        if (added == null || !added.getEffect().equals(ModMobEffects.ETERNAL_CROWN.get())) {
            return;
        }
        boostExistingEffects(entity);
    }

    private static void boostExistingEffects(LivingEntity entity) {
        // 先快照：下面 addEffect 会修改 activeEffects，遍历原集合会并发修改
        List<MobEffectInstance> active = new ArrayList<>(entity.getActiveEffects());
        for (MobEffectInstance instance : active) {
            MobEffect effect = instance.getEffect();
            // 不含永恒王冠自己；只处理正面、非瞬间效果
            if (effect.equals(ModMobEffects.ETERNAL_CROWN.get()) || !effect.isBeneficial()
                    || effect.isInstantenous()) {
                continue;
            }
            int oldDuration = instance.getDuration();
            int oldAmplifier = instance.getAmplifier();
            // 无限时长（-1）保持不变；其余按当前时长 +16%，最低 +1 秒
            int newDuration = oldDuration < 0 ? oldDuration : oldDuration + Math.max(BOOST_MIN_TICKS,
                    (int) Math.floor(oldDuration * BOOST_DURATION_RATIO));
            // 已经达到或超过上限时保持不变，绝不把等级往下压
            int cap = amplifierCap(effect);
            int newAmplifier = oldAmplifier >= cap ? oldAmplifier : Math.min(oldAmplifier + BOOST_LEVELS, cap);
            if (newAmplifier == oldAmplifier && newDuration == oldDuration) {
                continue;
            }
            entity.addEffect(new MobEffectInstance(effect, newDuration, newAmplifier,
                    instance.isAmbient(), instance.isVisible(), instance.showIcon()));
        }
    }

    /** 有明确设计上限的本模组效果按上限封顶；其他效果尝试提到 amplifier 127。 */
    private static int amplifierCap(MobEffect effect) {
        if (effect.equals(ModMobEffects.STARLIGHT_SHADOW.get())) {
            return 0; // 星光之影最高 I 级
        }
        return AMPLIFIER_CAP;
    }

    // ---------------------------------------------------------------- 伤害事件：魔法/虚空减免 + 攻击力削减上限

    @SubscribeEvent
    public static void onLivingDamage(LivingDamageEvent event) {
        LivingEntity target = event.getEntity();
        if (target.level().isClientSide) {
            return;
        }
        DamageSource source = event.getSource();
        // 星光之影的反伤 / 额外伤害是独立通道，不吃本效果
        if (StarlightShadowHandler.isCustomDamage(source)) {
            return;
        }

        // 受击者：永恒王冠 + 幸运 ≥ 20 → 魔法 / 虚空伤害降低
        if (target.hasEffect(ModMobEffects.ETERNAL_CROWN.get()) && isMagicOrVoid(source)) {
            int luck = effectLevel(target, MobEffects.LUCK);
            if (luck >= LUCK_THRESHOLD) {
                int steps = (luck - LUCK_THRESHOLD) / LUCK_STEP;
                double reduction = Math.min(LUCK_REDUCTION_MAX, steps * LUCK_REDUCTION_STEP);
                if (reduction > 0.0D) {
                    event.setAmount((float) (event.getAmount() * (1.0D - reduction)));
                }
            }
        }

        // 攻击者：永恒王冠 + 攻击力 → 每次攻击削减目标生命值上限
        Entity attackerEntity = source.getEntity();
        if (attackerEntity instanceof LivingEntity attacker && attacker != target
                && attacker.hasEffect(ModMobEffects.ETERNAL_CROWN.get())
                && !isMagic(source)) {
            cutTargetMaxHealth(attacker, target);
        }
    }

    private static boolean isMagic(DamageSource source) {
        return source.is(DamageTypes.MAGIC) || source.is(DamageTypes.INDIRECT_MAGIC);
    }

    private static boolean isMagicOrVoid(DamageSource source) {
        return isMagic(source) || source.is(DamageTypes.FELL_OUT_OF_WORLD);
    }

    private static int effectLevel(LivingEntity entity, MobEffect effect) {
        MobEffectInstance instance = entity.getEffect(effect);
        return instance == null ? 0 : instance.getAmplifier() + 1;
    }

    private static void cutTargetMaxHealth(LivingEntity attacker, LivingEntity target) {
        double attack = attacker.getAttributeValue(Attributes.ATTACK_DAMAGE);
        if (attack < ATTACK_THRESHOLD) {
            return;
        }
        int steps = (int) Math.floor(attack / ATTACK_STEP);
        double percent = Math.min(CUT_PERCENT_MAX, steps * CUT_PERCENT_PER_STEP);
        if (percent <= 0.0D) {
            return;
        }

        AttributeInstance maxHealth = target.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth == null) {
            return;
        }
        double currentMax = maxHealth.getValue(); // 已包含之前的削减
        double reduction = Math.max(MIN_CUT_AMOUNT, currentMax * percent);
        // 目标生命值上限最低保留 1 点
        reduction = Math.min(reduction, Math.max(0.0D, currentMax - MIN_TARGET_MAX_HEALTH));
        if (reduction <= 0.0D) {
            return;
        }

        HealthCut cut = HEALTH_CUTS.get(target.getUUID());
        long now = target.level().getGameTime();
        // 未过期的旧削减与本次叠加；已过期的视为清零（正常情况下 tick 清理已移除）
        double total = (cut != null && now <= cut.expireAt()) ? cut.amount() + reduction : reduction;
        maxHealth.removeModifier(MAX_HEALTH_CUT_UUID);
        maxHealth.addTransientModifier(new AttributeModifier(MAX_HEALTH_CUT_UUID, "eternal_crown_health_cut",
                -total, AttributeModifier.Operation.ADDITION));
        if (target.getHealth() > target.getMaxHealth()) {
            target.setHealth(target.getMaxHealth());
        }
        HEALTH_CUTS.put(target.getUUID(), new HealthCut(target, total, now + CUT_DURATION_TICKS));
    }

    // ---------------------------------------------------------------- 暴击伤害（生命值上限 ≥160，当前生命每 30 点 +16%）

    @SubscribeEvent
    public static void onCriticalHit(CriticalHitEvent event) {
        if (!event.isVanillaCritical()) {
            return;
        }
        Player player = event.getEntity();
        if (!player.hasEffect(ModMobEffects.ETERNAL_CROWN.get()) || player.getMaxHealth() < HEALTH_THRESHOLD) {
            return;
        }
        int steps = (int) Math.floor(player.getHealth() / CRIT_HEALTH_STEP);
        if (steps <= 0) {
            return;
        }
        float factor = (float) (1.0D + Math.min(CRIT_DAMAGE_MAX, steps * CRIT_DAMAGE_STEP));
        event.setDamageModifier(event.getDamageModifier() * factor);
    }

    // ---------------------------------------------------------------- 清理到期的生命值上限削减

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || HEALTH_CUTS.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<UUID, HealthCut>> iterator = HEALTH_CUTS.entrySet().iterator();
        while (iterator.hasNext()) {
            HealthCut cut = iterator.next().getValue();
            LivingEntity target = cut.target();
            if (target.isRemoved() || target.isDeadOrDying()) {
                iterator.remove();
                continue;
            }
            if (target.level().getGameTime() > cut.expireAt()) {
                AttributeInstance maxHealth = target.getAttribute(Attributes.MAX_HEALTH);
                if (maxHealth != null) {
                    maxHealth.removeModifier(MAX_HEALTH_CUT_UUID);
                }
                iterator.remove();
            }
        }
    }

    /** 服务器停止时清空静态表，避免跨存档/跨世界残留实体引用。 */
    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        HEALTH_CUTS.clear();
    }
}
