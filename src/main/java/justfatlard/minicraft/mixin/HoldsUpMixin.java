package justfatlard.minicraft.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import justfatlard.minicraft.Main;
import net.minecraft.world.level.block.BannerBlock;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.world.level.block.CandleCakeBlock;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.WallBannerBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A cake stands on a miniature, and a sign or a banner on it or against it. Each asks that what
 * holds it be solid, which the game never says of a block whose shape is not in its state.
 */
@Mixin({CakeBlock.class, CandleCakeBlock.class, StandingSignBlock.class, WallSignBlock.class, BannerBlock.class, WallBannerBlock.class})
public abstract class HoldsUpMixin {
	@WrapOperation(method = "canSurvive", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;isSolid()Z"))
	private boolean minicraft$onAMiniature(BlockState holding, Operation<Boolean> original) {
		return holding.is(Main.MINIATURE) || original.call(holding);
	}
}
