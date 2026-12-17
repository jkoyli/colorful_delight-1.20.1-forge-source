package cn.autoforged.colorful_delight_1791606760.entity;

import cn.autoforged.colorful_delight_1791606760.item.ModItems;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 被投掷出去的「飞刃」：物品形态的投掷物。
 *
 * <p>规则：</p>
 * <ul>
 *   <li>飞行中渲染的是投出去的那件武器本身（与原版投掷物一致）；</li>
 *   <li>飞行阶段最多存在 30 秒（600 tick），到时自动消失；</li>
 *   <li>命中方块后改为「插地」状态：停在命中点、不再参与物理与碰撞，客户端用原版金剑
 *       模型立在地面上（见 {@code client.ThrownBladeRenderer}），插地后最多再存在 30 秒；</li>
 *   <li>命中实体时造成「武器原伤害」——物品自带 ATTACK_DAMAGE 修饰符换算出的数值
 *       （菜刀 12.6、钻石剑 7 这种），再叠加 {@link #applicableEnchantments() 白名单}
 *       里附魔的直接伤害加成（锋利 / 亡灵杀手 / 节肢杀手，按目标生物类型结算），随后消失；</li>
 *   <li>横扫、火焰附加、击退这类二次伤害 / 附带效果不参与——投掷命中的是一段直接伤害。
 *       穿刺是 3 叉戟专属，而投掷只允许剑 / 斧 / 星辰菜刀，天然不会出现；</li>
 *   <li>不产生掉落物（投出去的是投影，本体一直在手上）。</li>
 * </ul>
 */
public class ThrownBlade extends ThrowableItemProjectile {

    /** 飞行阶段最长存在时间：30 秒。 */
    private static final int FLIGHT_LIFETIME_TICKS = 30 * 20;

    /** 插地后的最长存在时间：30 秒。 */
    private static final int STUCK_LIFETIME_TICKS = 30 * 20;

    /** 是否已经插在地面 / 方块上（同步给客户端，用于切换渲染姿态）。 */
    private static final EntityDataAccessor<Boolean> DATA_STUCK =
            SynchedEntityData.defineId(ThrownBlade.class, EntityDataSerializers.BOOLEAN);

    /**
     * 白名单：只有这里列出的附魔才会给投掷伤害加成。
     *
     * <p>刻意写成运行时懒加载而不是静态 final 字段：如果类初始化时就去摸
     * {@link Enchantments}，可能在原版 Bootstrap 之前把附魔注册表提前初始化，
     * 所以等到真正命中时再取。</p>
     *
     * <p>要加新的生效附魔（例如某个直接加伤害的模组附魔），往这个 List 里加即可；
     * 横扫之刃 / 火焰附加 / 击退这类二次伤害或附带效果不要放进来。</p>
     */
    private static List<Enchantment> APPLICABLE;

    /** 已经插地了多少 tick（仅服务端计数）。 */
    private int stuckTicks;

    private static List<Enchantment> applicableEnchantments() {
        List<Enchantment> cached = APPLICABLE;
        if (cached == null) {
            cached = List.of(Enchantments.SHARPNESS, Enchantments.SMITE, Enchantments.BANE_OF_ARTHROPODS);
            APPLICABLE = cached;
        }
        return cached;
    }

    public ThrownBlade(EntityType<? extends ThrownBlade> type, Level level) {
        super(type, level);
    }

    public ThrownBlade(Level level, LivingEntity shooter, ItemStack stack) {
        super(ModEntities.THROWN_BLADE.get(), shooter, level);
        this.setItem(stack);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.getEntityData().define(DATA_STUCK, false);
    }

    @Override
    protected Item getDefaultItem() {
        return ModItems.STAR_KNIFE_WHITE.get();
    }

    /** 是否已插在地面 / 方块上。 */
    public boolean isStuck() {
        return this.getEntityData().get(DATA_STUCK);
    }

    private void setStuck(boolean stuck) {
        this.getEntityData().set(DATA_STUCK, stuck);
    }

    @Override
    public void tick() {
        if (this.isStuck()) {
            // 插地后不再调用原版投掷物 tick：不移动、不做碰撞检测，只倒计时 30 秒
            if (!this.level().isClientSide && ++this.stuckTicks > STUCK_LIFETIME_TICKS) {
                this.discard();
            }
            return;
        }
        super.tick();
        if (!this.level().isClientSide && this.tickCount > FLIGHT_LIFETIME_TICKS) {
            this.discard();
        }
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        super.onHitEntity(result);
        if (this.level().isClientSide) {
            return;
        }
        Entity target = result.getEntity();
        LivingEntity owner = this.getOwner() instanceof LivingEntity living ? living : null;
        float damage = this.getBladeDamage();
        if (target instanceof LivingEntity livingTarget) {
            damage += this.getEnchantmentDamage(livingTarget);
        }
        target.hurt(this.damageSources().thrown(this, owner), damage);
        this.discard();
    }

    @Override
    protected void onHitBlock(BlockHitResult result) {
        super.onHitBlock(result);
        if (this.level().isClientSide) {
            return;
        }
        // 插在命中点：停住移动、切到插地状态，开始重新计 30 秒
        Vec3 hit = result.getLocation();
        this.setPos(hit.x, hit.y, hit.z);
        this.setDeltaMovement(Vec3.ZERO);
        this.stuckTicks = 0;
        this.setStuck(true);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("Stuck", this.isStuck());
        tag.putInt("StuckTicks", this.stuckTicks);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        this.setStuck(tag.getBoolean("Stuck"));
        this.stuckTicks = tag.getInt("StuckTicks");
    }

    /**
     * 武器原伤害：把物品上 ATTACK_DAMAGE 的修饰符按原版属性算法合起来，
     * 再加上玩家基础 1 点（和 tooltip 上显示的数值一致）。
     */
    private float getBladeDamage() {
        ItemStack stack = this.getItem();
        double addition = 0.0D;
        double multiplyBase = 0.0D;
        double multiplyTotal = 1.0D;
        for (AttributeModifier modifier : stack.getAttributeModifiers(EquipmentSlot.MAINHAND)
                .get(Attributes.ATTACK_DAMAGE)) {
            AttributeModifier.Operation operation = modifier.getOperation();
            if (operation == AttributeModifier.Operation.ADDITION) {
                addition += modifier.getAmount();
            } else if (operation == AttributeModifier.Operation.MULTIPLY_BASE) {
                multiplyBase += modifier.getAmount();
            } else {
                multiplyTotal *= 1.0D + modifier.getAmount();
            }
        }
        return (float) ((1.0D + addition) * (1.0D + multiplyBase) * multiplyTotal);
    }

    /** 白名单内附魔的直接伤害加成；名单外的附魔一律不参与结算。 */
    private float getEnchantmentDamage(LivingEntity target) {
        ItemStack stack = this.getItem();
        float bonus = 0.0F;
        for (Enchantment enchantment : applicableEnchantments()) {
            int level = EnchantmentHelper.getItemEnchantmentLevel(enchantment, stack);
            if (level > 0) {
                bonus += enchantment.getDamageBonus(level, target.getMobType());
            }
        }
        return bonus;
    }
}
