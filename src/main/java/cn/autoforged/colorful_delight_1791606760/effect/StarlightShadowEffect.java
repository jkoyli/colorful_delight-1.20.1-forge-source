package cn.autoforged.colorful_delight_1791606760.effect;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeMap;

/**
 * 「星光之影」：星辰水与附魔星辰水的共有效果，最高 1 级。
 *
 * <p>本类只负责「每 tick 刷新属性加成」这一件事（夜视 → 生命上限、海豚的恩惠 → 攻击力，见
 * {@link StarlightShadowHandler#updateAttributeBonuses}），其余效果全部由
 * {@link StarlightShadowHandler} 通过事件实现：</p>
 * <ul>
 *   <li>反伤 16%（自定义伤害类型 {@code starlight_reflection}，不受任何本模组效果增幅）；</li>
 *   <li>幸运 → 造成最终伤害 +2%/级、受到最终伤害 −4%/级；</li>
 *   <li>夜视 → 生命上限 +6%/级、受到治疗 +4%/级；</li>
 *   <li>海豚的恩惠 → 攻击力 +6%/级、暴击伤害 +8%/级；</li>
 *   <li>水下呼吸 → 魔法伤害 +6%/级、额外伤害 +4%/级；</li>
 *   <li>村庄英雄 → 命中时追加 6%/级（生命值上限，最多按 1200 点记录）的额外伤害。</li>
 * </ul>
 *
 * <p>属性加成不随本效果等级变化（本效果只授予 I 级），而是随对应的原版效果等级动态变化。</p>
 */
public class StarlightShadowEffect extends MobEffect {

    /** 青色星辰水图标对应的代表色（青色）。 */
    private static final int COLOR = 0x00E5FF;

    public StarlightShadowEffect() {
        super(MobEffectCategory.BENEFICIAL, COLOR);
    }

    @Override
    public boolean isDurationEffectTick(int duration, int amplifier) {
        return true;
    }

    @Override
    public void applyEffectTick(LivingEntity entity, int amplifier) {
        if (!entity.level().isClientSide) {
            StarlightShadowHandler.updateAttributeBonuses(entity);
        }
    }

    /** 效果结束 / 被清除 / 被牛奶解掉时，把动态属性修饰符摘掉并把当前血量压回新上限。 */
    @Override
    public void removeAttributeModifiers(LivingEntity entity, AttributeMap attributes, int amplifier) {
        super.removeAttributeModifiers(entity, attributes, amplifier);
        StarlightShadowHandler.clearAttributeBonuses(entity);
    }
}
