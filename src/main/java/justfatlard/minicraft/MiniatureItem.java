package justfatlard.minicraft;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;

/**
 * A miniature as an item. One held as a weapon is set down only when sneaking, as Knick Knacks
 * sets things down: otherwise a use aimed at a block is the weapon's own, a spear's charge, and
 * not the miniature planted on whatever is in front of it.
 */
public class MiniatureItem extends BlockItem {
	public MiniatureItem(Block block, Properties properties) {
		super(block, properties);
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		Player player = context.getPlayer();
		if (player != null && !player.isSecondaryUseActive() && isWeapon(context.getItemInHand())) return InteractionResult.PASS;
		return super.useOn(context);
	}

	/** Whether this is a miniature made to be held as a weapon: it carries what the weapon fights with. */
	static boolean isWeapon(ItemStack stack) {
		return stack.has(DataComponents.WEAPON) || stack.has(DataComponents.KINETIC_WEAPON);
	}
}
