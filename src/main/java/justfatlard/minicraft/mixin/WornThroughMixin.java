package justfatlard.minicraft.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import justfatlard.minicraft.Worn;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A miniature worn as a helmet, worn through: the helmet breaks and the miniature stays; see {@link Worn#wearOut}. */
@Mixin(ItemStack.class)
abstract class WornThroughMixin {
	@WrapOperation(method = "applyDamage", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;shrink(I)V"))
	private void minicraft$keepTheMiniature(ItemStack stack, int count, Operation<Void> original) {
		if (!Worn.wearOut(stack)) original.call(stack, count);
	}
}
