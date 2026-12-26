package justfatlard.minicraft.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import justfatlard.minicraft.Main;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A painting hangs on a miniature: see {@link HoldsUpMixin}. */
@Mixin(HangingEntity.class)
public abstract class HangingEntityMixin {
	@WrapOperation(method = "isSupportingBlock", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;isSolid()Z"))
	private static boolean minicraft$onAMiniature(BlockState holding, Operation<Boolean> original) {
		return holding.is(Main.MINIATURE) || original.call(holding);
	}
}
