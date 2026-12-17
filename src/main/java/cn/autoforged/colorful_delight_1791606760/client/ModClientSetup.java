package cn.autoforged.colorful_delight_1791606760.client;

import cn.autoforged.colorful_delight_1791606760.ColorfulDelight;
import cn.autoforged.colorful_delight_1791606760.entity.ModEntities;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 客户端渲染注册：被投掷出去的飞刃交给 {@link ThrownBladeRenderer}——
 * 飞行中画投出去的那件武器本身（附魔光效、耐久损坏贴图随之变化），
 * 插地后改为原版金剑模型立在地面上。
 *
 * <p>加 {@code value = Dist.CLIENT} 保证服务端不会加载这个类。</p>
 */
@Mod.EventBusSubscriber(modid = ColorfulDelight.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ModClientSetup {

    private ModClientSetup() {
    }

    @SubscribeEvent
    public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.THROWN_BLADE.get(), ThrownBladeRenderer::new);
    }
}
