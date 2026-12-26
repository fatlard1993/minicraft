package justfatlard.minicraft.mixin;

import java.util.function.Supplier;

import justfatlard.minicraft.Main;
import justfatlard.minicraft.dream.Dreaming;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A block broken in the dream leaves nothing but a miniature: no rubble to fill a dreamer's pack, and no experience, which would wake with them. */
@Mixin(Block.class)
public abstract class BlockMixin {
	@Inject(method = "popResource(Lnet/minecraft/world/level/Level;Ljava/util/function/Supplier;Lnet/minecraft/world/item/ItemStack;)V", at = @At("HEAD"), cancellable = true)
	private static void minicraft$dreamRubble(Level level, Supplier<ItemEntity> made, ItemStack stack, CallbackInfo ci) {
		if (Dreaming.isDream(level) && !stack.is(Main.MINIATURE_ITEM)) ci.cancel();
	}

	@Inject(method = "popExperience", at = @At("HEAD"), cancellable = true)
	private void minicraft$dreamExperience(ServerLevel level, BlockPos pos, int amount, CallbackInfo ci) {
		if (Dreaming.isDream(level)) ci.cancel();
	}
}
