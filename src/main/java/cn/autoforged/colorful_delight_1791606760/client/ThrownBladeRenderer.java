package cn.autoforged.colorful_delight_1791606760.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import cn.autoforged.colorful_delight_1791606760.entity.ThrownBlade;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;

/**
 * 「飞刃」的客户端渲染：
 * <ul>
 *   <li>飞行中：与原版 {@code ThrownItemRenderer} 一样，按投出去的那件武器本身渲染；</li>
 *   <li>插地后：仍按投出去的那件武器本身渲染（附魔光效、耐久外观都跟着走），只是改为
 *       竖直插在地面上并略微倾斜，一直显示到实体在服务端到期消失（最多 30 秒）。</li>
 * </ul>
 *
 * <p>插地姿态用 {@link ItemDisplayContext#NONE} 渲染（不套用模型自带的 display 变换），
 * 这样模型就是原点居中的 1×1 卡片，由这里直接控制缩放、朝向和埋入地面的深度。</p>
 */
public class ThrownBladeRenderer extends EntityRenderer<ThrownBlade> {

    private final ItemRenderer itemRenderer;

    public ThrownBladeRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.itemRenderer = context.getItemRenderer();
        this.shadowRadius = 0.2F;
    }

    @Override
    protected int getBlockLightLevel(ThrownBlade entity, BlockPos pos) {
        // 保持原注册的 fullBright 行为（飞行时高亮）；插地后使用正常世界光照
        return entity.isStuck() ? super.getBlockLightLevel(entity, pos) : 15;
    }

    @Override
    public void render(ThrownBlade entity, float entityYaw, float partialTicks, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight) {
        if (entity.isStuck()) {
            this.renderStuck(entity, poseStack, buffer, packedLight);
        } else if (entity.tickCount >= 2
                || !(this.entityRenderDispatcher.camera.getEntity().distanceToSqr(entity) < 12.25D)) {
            this.renderFlying(entity, poseStack, buffer, packedLight);
        }
        super.render(entity, entityYaw, partialTicks, poseStack, buffer, packedLight);
    }

    /** 飞行中：复刻原版 ThrownItemRenderer 的姿态（原注册参数 scale=1.0、fullBright=true）。 */
    private void renderFlying(ThrownBlade entity, PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        poseStack.pushPose();
        poseStack.mulPose(this.entityRenderDispatcher.cameraOrientation());
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));
        this.itemRenderer.renderStatic(entity.getItem(), ItemDisplayContext.GROUND, packedLight,
                OverlayTexture.NO_OVERLAY, poseStack, buffer, entity.level(), entity.getId());
        poseStack.popPose();
    }

    /** 插地后：投出去的武器本身，剑尖朝下、略微倾斜，底部埋入地面。 */
    private void renderStuck(ThrownBlade entity, PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        poseStack.pushPose();
        // 卡片中心抬到地面上方：缩放 0.6 → 卡片高 0.6 格，中心 0.22 → 底边埋入地面 0.08 格
        poseStack.translate(0.0D, 0.22D, 0.0D);
        // 朝向镜头，避免从侧面看只剩一条线
        poseStack.mulPose(this.entityRenderDispatcher.cameraOrientation());
        // 物品贴图整体旋转 180° 使尖端朝下，再向一侧倾斜 18° 形成插地姿态
        poseStack.mulPose(Axis.ZP.rotationDegrees(180.0F + 18.0F));
        poseStack.scale(0.6F, 0.6F, 0.6F);
        this.itemRenderer.renderStatic(entity.getItem(), ItemDisplayContext.NONE, packedLight,
                OverlayTexture.NO_OVERLAY, poseStack, buffer, entity.level(), entity.getId());
        poseStack.popPose();
    }

    @Override
    public ResourceLocation getTextureLocation(ThrownBlade entity) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
