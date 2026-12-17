package justfatlard.minicraft.mixin;

import justfatlard.minicraft.Chips;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RedstoneTorchBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A torch in a box being run through its states is never toggled too often, and its toggles are
 * not recorded: see {@link Chips}.
 */
@Mixin(RedstoneTorchBlock.class)
public abstract class RedstoneTorchMixin {
	@Inject(method = "isToggledTooFrequently", at = @At("HEAD"), cancellable = true)
	private static void minicraft$notWhileRunning(Level level, BlockPos pos, boolean add, CallbackInfoReturnable<Boolean> info) {
		if (level instanceof ServerLevel server && Chips.running(server, pos)) info.setReturnValue(false);
	}
}
