# 客户端 / 实体索引与玩法映射

> 本文件维护客户端与实体相关类的索引，以及「玩法规则 → 实现位置」的对照。改客户端渲染、实体行为或玩法数值前先读这里。

## 1. 客户端与入口

| 文件 | 作用 |
|---|---|
| `ColorfulDelight.java` | `@Mod` 入口，向 mod 总线注册 ModItems / ModCreativeTabs / ModMobEffects / ModEnchantments / ModEntities |
| `client/ModClientSetup.java` | `Dist.CLIENT` 的 MOD 总线订阅者；把 `thrown_blade` 注册为 `ThrownBladeRenderer`（服务端不加载该类） |
| `client/ThrownBladeRenderer.java` | 飞刃渲染：飞行时按投出的武器本身（原版投掷物姿态，fullBright）；插地后**仍按投出的武器本身**渲染（`ItemDisplayContext.NONE` 自控姿态），整体旋转使尖端朝下、侧倾约 18° 插入地面（billboard 面向镜头），底部埋入约 0.08 格 |

## 2. 实体 `entity/`

| 文件 | 作用 |
|---|---|
| `ModEntities.java` | 注册 `thrown_blade`（0.4×0.4，追踪 4 格，10 tick 同步） |
| `ThrownBlade.java` | 投掷物实体（`ThrowableItemProjectile`）：飞行最长 30 秒；命中方块后置 `Stuck` 同步状态并停在命中点，插地后再停留 30 秒（跳过原版投掷物 tick）；命中实体造成武器原伤害后消失；`Stuck`/`StuckTicks` 写入 NBT |

## 3. 玩法与实现映射

- 染色之星 = 8 同色染料围 1 下界之星（`ModRecipeProvider.addStarRecipe`）；钻石刀切 → 碎片×4 + 粉末×6（`addCutting`）。
- 碎片 → 厨锅星辰水（`addWaterRecipe`），星辰水 + 附魔金苹果 → 附魔星辰水（`addEnchantedWaterRecipe`，NBT 容器）。
- 金苹果 + 碎片×2 + 红石 + 钻石 → 星辰苹果（`addAppleRecipe`）；任意菜刀切苹果 → 苹果片×4（`addAppleCutting`）；苹果 → 附魔苹果（`addEnchantedAppleRecipe`）。
- 染色之星 → 蛋糕（一次 8 个，`addCakeRecipe`）/ 花茶（`addFlowerTeaRecipe`）/ 附魔花茶（`addEnchantedFlowerTeaRecipe`）。
- 食物效果与时长在 `ModItems`（水 6600 tick、苹果 1800、附魔苹果 12600、片为 1/4、粉末 200、蛋糕 12600、花茶 6600）；实际效果逻辑在 `Star*Item`/`Enchanted*Item`/`DrinkableItem`。
- 星芒战斗（双鸢花/闪耀之星/霜响）在 `effect/*Handler` 与 `StarlightCombatHandler`；飞刃投掷在 `BladeThrowHandler` + `ThrownBlade` + `FlyingBladeEnchantment`（星芒武器还可由 `StarKnifeItem` 触发）；插地形态在 `client/ThrownBladeRenderer`（按投出的武器本身渲染，尖端插地，插地后最多 30 秒）。
- 星光之影（星辰水 / 附魔星辰水共有）：`ModMobEffects.STARLIGHT_SHADOW` + `StarlightShadowEffect` + `StarlightShadowHandler`，授予在 `ModItems.registerWater` / `buildEnchantedFood`；详细规则与伤害通道见 §5。
- 永恒王冠（星辰苹果 / 附魔星辰苹果共有）：`ModMobEffects.ETERNAL_CROWN` + `EternalCrownEffect` + `EternalCrownHandler`，授予在 `ModItems.registerApple` / `buildEnchantedAppleFood`；详细规则见 §6。

## 4. 飞刃行为约定（当前实现采用）

- 飞行阶段：渲染投出的武器本身（`entity.getItem()`），最长 30 秒（600 tick）。
- 命中实体：造成「武器原伤害 + 锋利/亡灵杀手/节肢杀手附魔加成」后消失（沿用旧行为）。
- 命中方块：停在命中点插地；插地后从落地时刻重新计 30 秒，期间不移动、不做碰撞检测；不产生掉落物。
- 附魔光效、耐久外观跟随投出的物品栈（飞行与插地两阶段都是）。

## 5. 星光之影（星辰水 / 附魔星辰水共有，最高 I 级）

**注册与授予**
- 效果：`ModMobEffects.STARLIGHT_SHADOW` → `starlight_shadow`；`StarlightShadowEffect`（每 tick 刷新属性），事件逻辑全部在 `StarlightShadowHandler`。
- 授予：`ModItems.registerWater` 与 `buildEnchantedFood` 各加一条 `STARLIGHT_SHADOW`（I 级，`WATER_DURATION` = 6600 tick = 5:30）。
- 图标：`textures/mob_effect/starlight_shadow.png`（复制自青色星辰水贴图，16×16）；语言键 `effect.colorful_delight_1791606760.starlight_shadow`（zh: 星光之影 / en: Starlight Shadow）。

**条件加成**（L = 对应原版效果的等级 = amplifier + 1；没有该效果则为 0；各项分别封顶）

| 条件 | 效果 | 上限 | 实现位置 |
|---|---|---|---|
| 反伤（无需条件） | 受到有实体的伤害时，对攻击者反伤 16%（取攻击方造成伤害的 16%，不按玩家实际受到的伤害算） | — | `StarlightShadowHandler.onLivingHurt`（HIGHEST）+ `onServerTick` 延迟结算 |
| 幸运 | 造成最终伤害 +2%×L；受到最终伤害 −4%×L | +50% / −30% | `onLivingDamage`（`LivingDamageEvent`，护甲后） |
| 夜视 | 生命上限 +6%×L；受到治疗 +4%×L | +24% / +16% | `updateAttributeBonuses`（`MAX_HEALTH` MULTIPLY_TOTAL）/ `onLivingHeal` |
| 海豚的恩惠 | 攻击力 +6%×L；暴击伤害 +8%×L | +24% / +32% | `updateAttributeBonuses`（`ATTACK_DAMAGE` MULTIPLY_TOTAL）/ `onCriticalHit` |
| 水下呼吸 | 魔法伤害 +6%×L；额外伤害 +4%×L | +24% / +16% | `onLivingDamage`（魔法类型伤害段）/ 村庄英雄额外伤害生成时乘入 |
| 村庄英雄 | 命中时额外造成 生命值上限 × 6%×L 的额外伤害（生命值上限最多按 1200 点记录） | 24% | `onLivingDamage` 触发 + `onServerTick` 延迟结算 |

**伤害通道约定（实现取舍）**
- 反伤：`LivingHurtEvent` 以 `HIGHEST` 优先级读取本次受击的原始伤害（攻击方造成的伤害，未计受击方护甲与本模组其他效果），×16% 后延迟到下一个服务端 tick，以自定义伤害类型 `colorful_delight_1791606760:starlight_reflection` 结算给攻击者（归因给反伤者）。自定义类型带 `data/minecraft/tags/damage_type/bypasses_armor.json`、`bypasses_enchantments.json`、`bypasses_resistance.json` 标签，绕过护甲/保护附魔/抗性提升；`StarlightShadowHandler.isCustomDamage` 让本模组所有增伤/减伤（安和、星尘、双鸢花、闪耀之星、霜响、幸运）跳过它——因此反伤固定为原始伤害的 16%，不被任何效果增幅/减免，也不会触发二次反伤。
- 最终伤害（幸运）：`LivingDamageEvent` 里对非反伤伤害乘系数；对攻击者与受击者都生效。
- 魔法伤害：`DamageTypes.MAGIC` / `INDIRECT_MAGIC` 的伤害段（目前是霜响的 8% 生命值魔法伤害）；只对持有者造成的段乘 `1 + min(0.24, 0.06×L)`。
- 额外伤害：村庄英雄触发的独立追加段，自定义伤害类型 `colorful_delight_1791606760:starlight_extra`，与反伤同样延迟一 tick、同样绕过护甲/保护/抗性；触发条件 = 持有者用「非魔法、非自定义伤害」命中（近战、投射物、飞刃等），每次命中一段；金额 = `min(攻击者当前生命值上限, 1200) × min(0.24, 0.06×英雄等级) × (1 + min(0.16, 0.04×水下呼吸等级))`。该段只吃幸运的「造成最终伤害 +2%/级」（结算时在 `onLivingDamage` 里乘），不吃星尘/安和/双鸢花/闪耀之星/霜响等本模组其他效果。
- 暴击伤害：`CriticalHitEvent` 中仅真正的原版暴击（`isVanillaCritical()`）按 `1 + min(0.32, 0.08×L)` 放大 `damageModifier`。
- 属性：`StarlightShadowEffect.applyEffectTick` 每 tick 调 `StarlightShadowHandler.updateAttributeBonuses`（按夜视/海豚等级增删瞬态 MULTIPLY_TOTAL 修饰符并压当前血量），效果结束时 `removeAttributeModifiers` → `clearAttributeBonuses` 摘除并压低血量。
- 数据文件：`data/colorful_delight_1791606760/damage_type/starlight_reflection.json`、`starlight_extra.json`；`data/minecraft/tags/damage_type/{bypasses_armor,bypasses_enchantments,bypasses_resistance}.json`；死亡消息键 `death.attack.starlight_reflection[.item]`、`death.attack.starlight_extra[.item]`（中英各 4 条）。

## 6. 永恒王冠（星辰苹果 / 附魔星辰苹果共有，最高 I 级）

**注册与授予**
- 效果：`ModMobEffects.ETERNAL_CROWN` → `eternal_crown`；`EternalCrownEffect`（仅注册占位）+ `EternalCrownHandler`（全部事件逻辑）。
- 授予：`ModItems.registerApple`（星辰苹果，1800 tick）与 `buildEnchantedAppleFood`（附魔星辰苹果，12600 tick）各在效果列表**末尾**加一条 `ETERNAL_CROWN` I 级；苹果片不加。放最后是为了让同一次食用授予的其他效果先就位，王冠的“获得时强化”才能扫到它们。
- 图标：`textures/mob_effect/eternal_crown.png`（复制自青色星辰苹果贴图）；语言键 `effect.colorful_delight_1791606760.eternal_crown`（zh 永恒王冠 / en Eternal Crown）。

**规则**
- **获得时强化**：每次永恒王冠被加到实体身上（吃苹果 / 指令 / 其他来源）触发一次——遍历当时身上已有的**持续型正面效果**（`BENEFICIAL`、非瞬间），对其「持续时间 + max(20 tick, floor(当前时长 × 16%))」「等级 +2」；不含永恒王冠自己；无限时长（-1）不拉长；等级上限：星光之影最高 I 级（封顶，不提升），其他效果尝试提到 amplifier 127（原版同步按 byte 的上限）；已经达到/超过上限的不往下压。实现：`MobEffectEvent.Added`（王冠）→ `boostExistingEffects`，用 `LivingEntity.addEffect` 合并新 `MobEffectInstance`。
- **幸运**：幸运等级 L ≥ 20 时，每**额外** 2 点幸运（`floor((L-20)/2)`）→ 受到的**魔法 / 虚空**伤害 −2%，最多 −20%（L=22 起生效，L=60 封顶）；在 `LivingDamageEvent` 中乘到伤害上。
- **生命值**：**生命值上限 ≥ 160** 时，按**当前生命值**每 30 点 → 造成的暴击伤害 +16%，最多 +120%（`floor(当前生命值/30) × 16%`，封顶 120%）；在 `CriticalHitEvent`（仅 `isVanillaCritical()`）上放大 `damageModifier`。
- **攻击力 → 削减敌方生命值上限**：攻击力（`Attributes.ATTACK_DAMAGE` 总值）≥ 120 时，每 120 点攻击 → 每次攻击削减目标「当前生命值上限 × 0.1%」，单次封顶 0.8%（`floor(攻击/120) × 0.1%`，960 攻击时到 0.8% 封顶；0.1%/120 攻击在 0.02%~0.8% 的范围内取值）；削减量不足 1 点按 1 点扣；目标生命值上限最低保留 1 点。用临时属性修饰符（`MAX_HEALTH`，ADDITION，负值，UUID `7a8b9c0d-1e2f-4a3b-9c4d-5e6f7a8b9c0d`）实现，重复命中**叠加**；持续 10 秒，每次命中刷新；`ServerTickEvent` 到期移除；`ServerStoppedEvent` 清空静态表。削减量按命中时的**当前**生命值上限算（不是原始上限）。触发条件与星光之影的额外伤害一致：持有者用非魔法、非自定义伤害命中；魔法伤害（霜响）与星光之影的反伤/额外伤害通道不触发。
- **限制**：削减使用瞬态属性修饰符，不写入 NBT——服务器/存档重载后未到期的削减会丢失（≤10 秒窗口）；如需跨重载保留，要改为持久修饰符并持久化叠加量。
- 永恒王冠本身最高 I 级（只授予 amplifier 0）。
