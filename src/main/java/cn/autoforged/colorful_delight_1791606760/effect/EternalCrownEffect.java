package cn.autoforged.colorful_delight_1791606760.effect;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;

/**
 * 「永恒王冠」：星辰苹果与附魔星辰苹果的共有效果，最高 1 级。
 *
 * <p>本类只是效果注册占位（正面效果、青色图标），全部逻辑在 {@link EternalCrownHandler}：</p>
 * <ul>
 *   <li>获得时对身上已有的持续型正面效果做一次「持续时间 +16%（按当前时长，最低 +1 秒）、等级 +2」；</li>
 *   <li>幸运达到 20 后，每额外 2 点幸运 → 受到的魔法/虚空伤害 −2%，最多 −20%；</li>
 *   <li>生命值上限达到 160 后，当前每 30 点生命 → 造成的暴击伤害 +16%，最多 +120%；</li>
 *   <li>攻击力达到 120 后，当前每 120 点攻击 → 每次攻击削减目标 0.1% 生命值上限，单次封顶 0.8%，
 *       不足 1 点按 1 点扣；重复命中叠加，持续 10 秒、每次攻击刷新。</li>
 * </ul>
 */
public class EternalCrownEffect extends MobEffect {

    /** 青色星辰苹果图标对应的代表色（青色）。 */
    private static final int COLOR = 0x00E5FF;

    public EternalCrownEffect() {
        super(MobEffectCategory.BENEFICIAL, COLOR);
    }
}
