package justfatlard.minicraft.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import justfatlard.minicraft.Main;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** An item frame hangs on a miniature: see {@link HoldsUpMixin}. */
@Mixin(ItemFrame.class)
public abstract class ItemFrameMixin {
	@WrapOperation(method = "survives", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;isSolid()Z"))
	private boolean minicraft$onAMiniature(BlockState holding, Operation<Boolean> original) {
		return holding.is(Main.MINIATURE) || original.call(holding);
	}
}
