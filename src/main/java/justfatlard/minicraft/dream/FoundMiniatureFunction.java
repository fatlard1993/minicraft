package justfatlard.minicraft.dream;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import justfatlard.minicraft.Main;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.ValidationContext;
import net.minecraft.world.level.storage.loot.functions.LootItemConditionalFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

import java.util.Optional;
import java.util.Random;

/**
 * An item modifier, {@code minicraft-justfatlard:found_miniature}: the item becomes a miniature nobody
 * built, drawn as the dream's are ({@link Reveries#dream}) and different each time.
 */
public final class FoundMiniatureFunction extends LootItemConditionalFunction {
	private static final MapCodec<FoundMiniatureFunction> CODEC = RecordCodecBuilder.mapCodec(instance ->
		commonFields(instance).apply(instance, FoundMiniatureFunction::new));

	private FoundMiniatureFunction(Optional<Holder<LootItemCondition>> condition) {
		super(condition);
	}

	static void register() {
		Registry.register(BuiltInRegistries.LOOT_FUNCTION_TYPE, Identifier.fromNamespaceAndPath(Main.MOD_ID, "found_miniature"), CODEC);
	}

	@Override
	public MapCodec<FoundMiniatureFunction> codec() {
		return CODEC;
	}

	@Override
	protected ItemStack run(ItemStack stack, LootContext context) {
		return Reveries.dream(new Random(context.getRandom().nextLong()), context.getLevel().getServer());
	}

	@Override
	protected void validateCustom(ValidationContext context) {}
}
