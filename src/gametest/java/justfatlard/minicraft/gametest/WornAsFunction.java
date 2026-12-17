package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Bench;
import justfatlard.minicraft.BenchBlockEntity;
import justfatlard.minicraft.Copying;
import justfatlard.minicraft.Functions;
import justfatlard.minicraft.Ledger;
import justfatlard.minicraft.Looks;
import justfatlard.minicraft.Main;
import justfatlard.minicraft.Workshop;
import justfatlard.minicraft.Worn;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.piglin.PiglinAi;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Something worn on the head in the functional slot, and the miniature, worn, is that: a helmet's
 * armour, durability and enchantments, and its name and wear back with it out of a placed and broken
 * miniature, out of breaking one down and back onto the bench; worn through, the helmet goes and the
 * miniature stays. A carved pumpkin hides the gaze, a golden helmet is gold to a piglin, a creeper's
 * head halves a creeper's sight, a turtle shell gives breath. An anvil enchants and mends it as the
 * helmet. A copy wears the helmet spent on it.
 */
public final class WornAsFunction implements FabricClientGameTest {
	private static final int N = 2;
	private static final int WORN = 20;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.runCommand("gamemode survival @a");
			BlockPos bench = server.computeOnServer(s -> connection.getServerPlayer().blockPosition()).east(2);
			int plot = server.computeOnServer(s -> {
				s.overworld().setBlockAndUpdate(bench, Main.BENCH.defaultBlockState());
				return ((BenchBlockEntity) s.overworld().getBlockEntity(bench)).plot();
			});
			List<String> wrong = new ArrayList<>();

			ItemStack helmet = server.computeOnServer(WornAsFunction::sirHat);
			ItemStack hat = finish(server, connection, bench, plot, helmet, wrong);
			wrong.addAll(server.computeOnServer(s -> made(s, hat, plot)));

			server.runOnServer(s -> connection.getServerPlayer().setItemSlot(EquipmentSlot.HEAD, hat.copy()));
			context.waitTicks(3);
			double armour = server.computeOnServer(s -> connection.getServerPlayer().getAttributeValue(Attributes.ARMOR));
			if (armour != 2) wrong.add("worn as an iron helmet, the miniature gave " + armour + " armour, not an iron helmet's 2");
			server.runOnServer(s -> connection.getServerPlayer().setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY));

			wrong.addAll(server.computeOnServer(s -> placedAndBroken(s, connection.getServerPlayer(), hat)));
			wrong.addAll(server.computeOnServer(s -> brokenDown(s, connection.getServerPlayer(), bench, hat.copy())));
			wrong.addAll(server.computeOnServer(s -> backOnTheBench(s, connection.getServerPlayer(), bench, plot, hat.copy())));
			wrong.addAll(server.computeOnServer(s -> wornThrough(s, connection.getServerPlayer(), hat.copy())));
			wrong.addAll(server.computeOnServer(s -> copied(s, plot, hat)));
			wrong.addAll(server.computeOnServer(s -> countedAs(s, connection.getServerPlayer(), hat)));
			wrong.addAll(server.computeOnServer(s -> anvil(s, connection.getServerPlayer(), hat)));

			ItemStack shell = server.computeOnServer(s -> Bench.made(Looks.of(hat).orElseThrow().withFunction(Optional.empty()), new ItemStack(Items.TURTLE_HELMET), s.registryAccess()));
			server.runOnServer(s -> {
				connection.getServerPlayer().removeEffect(MobEffects.WATER_BREATHING);
				connection.getServerPlayer().setItemSlot(EquipmentSlot.HEAD, shell);
			});
			context.waitTicks(3);
			if (!server.computeOnServer(s -> connection.getServerPlayer().hasEffect(MobEffects.WATER_BREATHING))) wrong.add("worn as a turtle shell, the miniature gave no breath above water");
			server.runOnServer(s -> connection.getServerPlayer().setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY));

			if (!wrong.isEmpty()) throw new AssertionError(String.join("; ", wrong));
		}
		System.out.println("[minicraft-test] worn as function passed");
	}

	/** An iron helmet called Sir Hat, worn a little, with Protection II. */
	private static ItemStack sirHat(MinecraftServer server) {
		ItemStack helmet = new ItemStack(Items.IRON_HELMET);
		helmet.set(DataComponents.CUSTOM_NAME, Component.literal("Sir Hat"));
		helmet.setDamageValue(WORN);
		helmet.enchant(protection(server), 2);
		return helmet;
	}

	private static Holder<Enchantment> protection(MinecraftServer server) {
		return server.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.PROTECTION);
	}

	/** Whether this is Sir Hat as it went in: its name, its wear and its enchantment. */
	private static boolean isSirHat(MinecraftServer server, ItemStack stack, int damage) {
		return stack.is(Items.IRON_HELMET) && stack.getHoverName().getString().equals("Sir Hat") && stack.getDamageValue() == damage
			&& EnchantmentHelper.getItemEnchantmentLevel(protection(server), stack) == 2;
	}

	/** What finishing with the helmet in the slot made: worn on the head, an iron helmet's armour and durability, Sir Hat's wear and enchantment, the build drawn rather than the helmet. */
	private static List<String> made(MinecraftServer server, ItemStack hat, int plot) {
		List<String> wrong = new ArrayList<>();
		var equippable = hat.get(DataComponents.EQUIPPABLE);
		if (equippable == null || equippable.slot() != EquipmentSlot.HEAD) wrong.add("the miniature is not worn on the head: " + equippable);
		else if (equippable.assetId().isPresent()) wrong.add("worn, the miniature would be drawn as the helmet, not as its build");
		if (hat.getMaxDamage() != Items.IRON_HELMET.getDefaultInstance().getMaxDamage()) wrong.add("the miniature lasts " + hat.getMaxDamage() + ", not an iron helmet's " + Items.IRON_HELMET.getDefaultInstance().getMaxDamage());
		if (hat.getDamageValue() != WORN) wrong.add("the miniature is worn " + hat.getDamageValue() + ", not the helmet's " + WORN);
		if (EnchantmentHelper.getItemEnchantmentLevel(protection(server), hat) != 2) wrong.add("the miniature lost the helmet's Protection II");
		if (!Looks.of(hat).orElseThrow().function().equals(Optional.of(Items.IRON_HELMET))) wrong.add("the miniature is not worn as an iron helmet: " + Looks.of(hat).orElseThrow().function());
		if (!Ledger.get(server).project(plot).function().isEmpty()) wrong.add("the helmet was not spent on the miniature");
		return wrong;
	}

	/** Placed and broken, the miniature comes back worn as Sir Hat, wear and all. */
	private static List<String> placedAndBroken(MinecraftServer server, ServerPlayer player, ItemStack hat) {
		List<String> wrong = new ArrayList<>();
		ServerLevel level = server.overworld();
		BlockPos at = player.blockPosition().west(3);
		BlockState state = Main.MINIATURE.defaultBlockState();
		level.setBlockAndUpdate(at, state);
		var entity = level.getBlockEntity(at);
		entity.applyComponentsFromItemStack(hat);
		entity.setChanged();
		List<ItemStack> drops = Block.getDrops(level.getBlockState(at), level, at, entity, player, ItemStack.EMPTY);
		level.removeBlock(at, false);
		ItemStack back = drops.stream().filter(stack -> stack.is(Main.MINIATURE_ITEM)).findFirst().orElse(ItemStack.EMPTY);
		if (back.isEmpty()) return List.of("a placed miniature worn as a helmet dropped no miniature");
		if (!back.has(DataComponents.EQUIPPABLE) || back.getDamageValue() != WORN || EnchantmentHelper.getItemEnchantmentLevel(protection(server), back) != 2) {
			wrong.add("placed and broken, the miniature lost what it is worn as: " + back.getComponentsPatch());
		}
		if (!isSirHat(server, Worn.worn(back, server.registryAccess()), WORN)) wrong.add("placed and broken, the miniature no longer holds Sir Hat");
		return wrong;
	}

	/** Broken down at the bench, Sir Hat comes back to the player as he went in. */
	private static List<String> brokenDown(MinecraftServer server, ServerPlayer player, BlockPos bench, ItemStack hat) {
		player.getInventory().clearContent();
		player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, hat);
		if (!Bench.salvage(player, server.overworld(), bench, player.getMainHandItem())) return List.of("a miniature worn as a helmet would not break down");
		boolean back = false;
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) back |= isSirHat(server, player.getInventory().getItem(i), WORN);
		player.getInventory().clearContent();
		return back ? List.of() : List.of("broken down, the miniature did not give Sir Hat back with his name, wear and enchantment");
	}

	/** On the bench to be worked on again, Sir Hat is back in the functional slot. */
	private static List<String> backOnTheBench(MinecraftServer server, ServerPlayer player, BlockPos bench, int plot, ItemStack hat) {
		player.getInventory().clearContent();
		if (!Bench.edit(player, server.overworld(), bench, hat)) return List.of("a miniature worn as a helmet would not go back on the bench");
		Ledger ledger = Ledger.get(server);
		ItemStack slot = ledger.project(plot).function();
		List<String> wrong = new ArrayList<>();
		if (!isSirHat(server, slot, WORN)) wrong.add("back on the bench, the functional slot holds " + slot + ", not Sir Hat as he was");
		Workshop.clear(Workshop.level(server), plot, N);
		ledger.setFunction(plot, ItemStack.EMPTY);
		return wrong;
	}

	/** Worn through: the helmet goes, the miniature stays, worn as nothing. */
	private static List<String> wornThrough(MinecraftServer server, ServerPlayer player, ItemStack hat) {
		hat.hurtAndBreak(hat.getMaxDamage(), server.overworld(), player, broken -> {});
		if (hat.isEmpty()) return List.of("worn through, the miniature went with the helmet");
		List<String> wrong = new ArrayList<>();
		if (hat.has(DataComponents.EQUIPPABLE) || hat.has(DataComponents.MAX_DAMAGE)) wrong.add("worn through, the miniature is still worn as a helmet: " + hat.getComponentsPatch());
		if (Looks.of(hat).orElseThrow().function().isPresent()) wrong.add("worn through, the miniature still says it is worn as " + Looks.of(hat).orElseThrow().function());
		if (!Worn.worn(hat, server.registryAccess()).isEmpty()) wrong.add("worn through, the miniature still holds the helmet");
		return wrong;
	}

	/** A copy needs an iron helmet in the slot, and wears the one spent, as worn as it is. */
	private static List<String> copied(MinecraftServer server, int plot, ItemStack hat) {
		Ledger ledger = Ledger.get(server);
		List<String> wrong = new ArrayList<>();
		Copying.Plan plan = Copying.plan(hat).orElseThrow();
		if (!plan.needs().equals(Optional.of(Items.IRON_HELMET))) wrong.add("a copy of a miniature worn as an iron helmet does not need one: " + plan.needs());
		ledger.change(plot, Items.STONE, (long) N * N * N);
		ItemStack spare = new ItemStack(Items.IRON_HELMET);
		spare.setDamageValue(50);
		ledger.setFunction(plot, spare);
		Optional<ItemStack> function = Copying.offer(ledger.project(plot), Optional.of(plan)).function();
		if (function.isEmpty()) return List.of("an iron helmet in the slot does not serve for a copy worn as an iron helmet");
		ItemStack copy = Copying.copyOf(hat, plan, function, server.registryAccess());
		if (copy.getDamageValue() != 50 || EnchantmentHelper.getItemEnchantmentLevel(protection(server), copy) != 0) {
			wrong.add("the copy is not worn as the helmet spent on it: worn " + copy.getDamageValue() + ", protection " + EnchantmentHelper.getItemEnchantmentLevel(protection(server), copy));
		}
		ledger.setFunction(plot, ItemStack.EMPTY);
		check(Functions.refusal(new ItemStack(Items.IRON_HELMET)) == null, "an iron helmet is refused in the functional slot", wrong);
		check(Functions.refusal(new ItemStack(Items.CARVED_PUMPKIN)) == null, "a carved pumpkin is refused in the functional slot", wrong);
		check(Functions.refusal(hat) != null, "a miniature went in the functional slot", wrong);
		return wrong;
	}

	/** On an anvil, worn as an iron helmet: a helmet's enchantment from a book, and mended with an iron ingot. */
	private static List<String> anvil(MinecraftServer server, ServerPlayer player, ItemStack hat) {
		List<String> wrong = new ArrayList<>();
		player.experienceLevel = 30;
		Holder<Enchantment> respiration = server.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.RESPIRATION);
		net.minecraft.world.inventory.AnvilMenu anvil = new net.minecraft.world.inventory.AnvilMenu(0, player.getInventory());
		anvil.getSlot(0).set(hat.copy());
		anvil.getSlot(1).set(EnchantmentHelper.createBook(new net.minecraft.world.item.enchantment.EnchantmentInstance(respiration, 1)));
		anvil.createResult();
		check(EnchantmentHelper.getItemEnchantmentLevel(respiration, anvil.getSlot(2).getItem()) == 1, "an anvil did not put respiration on a miniature worn as an iron helmet", wrong);
		anvil.getSlot(1).set(new ItemStack(Items.IRON_INGOT));
		anvil.createResult();
		ItemStack mended = anvil.getSlot(2).getItem();
		check(mended.is(Main.MINIATURE_ITEM) && mended.getDamageValue() < WORN, "an iron ingot on an anvil did not mend a miniature worn as an iron helmet", wrong);
		anvil.getSlot(0).set(ItemStack.EMPTY);
		anvil.getSlot(1).set(ItemStack.EMPTY);
		return wrong;
	}

	/** Worn as a carved pumpkin, a golden helmet and a creeper's head: each as that thing worn would be. */
	private static List<String> countedAs(MinecraftServer server, ServerPlayer player, ItemStack hat) {
		List<String> wrong = new ArrayList<>();
		Looks stone = Looks.of(hat).orElseThrow().withFunction(Optional.empty());
		player.setItemSlot(EquipmentSlot.HEAD, Bench.made(stone, new ItemStack(Items.CARVED_PUMPKIN), server.registryAccess()));
		check(!LivingEntity.PLAYER_NOT_WEARING_DISGUISE_ITEM.test(player), "worn as a carved pumpkin, the miniature does not hide the wearer's gaze", wrong);
		player.setItemSlot(EquipmentSlot.HEAD, Bench.made(stone, new ItemStack(Items.GOLDEN_HELMET), server.registryAccess()));
		check(PiglinAi.isWearingSafeArmor(player), "worn as a golden helmet, a miniature of stone is not gold to a piglin", wrong);
		player.setItemSlot(EquipmentSlot.HEAD, hat.copy());
		check(!PiglinAi.isWearingSafeArmor(player), "worn as an iron helmet, a miniature of stone is gold to a piglin", wrong);
		check(LivingEntity.PLAYER_NOT_WEARING_DISGUISE_ITEM.test(player), "worn as an iron helmet, the miniature hides the wearer's gaze", wrong);
		var creeper = EntityTypes.CREEPER.create(server.overworld(), EntitySpawnReason.COMMAND);
		double bare = player.getVisibilityPercent(server.overworld(), creeper);
		player.setItemSlot(EquipmentSlot.HEAD, Bench.made(stone, new ItemStack(Items.CREEPER_HEAD), server.registryAccess()));
		double hidden = player.getVisibilityPercent(server.overworld(), creeper);
		check(hidden == bare * 0.5, "worn as a creeper's head, the miniature leaves a creeper seeing " + hidden + " of " + bare + ", not half", wrong);
		player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
		return wrong;
	}

	private static void check(boolean holds, String otherwise, List<String> wrong) {
		if (!holds) wrong.add(otherwise);
	}

	/** A stone build finished with this in the functional slot, put there as a player puts it, and taken out of the pack. */
	private static ItemStack finish(TestServerContext server, TestServerConnection connection, BlockPos bench, int plot, ItemStack function, List<String> wrong) {
		server.runOnServer(s -> {
			Ledger ledger = Ledger.get(s);
			if (ledger.project(plot).n() == 0) ledger.setSize(plot, N);
			ServerLevel workshop = Workshop.level(s);
			Workshop.prepare(workshop, plot, N);
			BlockPos box = Workshop.origin(plot);
			workshop.setBlock(box, Blocks.STONE.defaultBlockState(), 2);
			workshop.setBlock(box.east(), Blocks.STONE.defaultBlockState(), 2);
		});
		if (!server.computeOnServer(s -> Bench.putFunction(connection.getServerPlayer(), s.overworld(), bench, function.copy()))) wrong.add("an iron helmet was refused in the functional slot");
		if (!server.computeOnServer(s -> Bench.finish(connection.getServerPlayer(), s.overworld(), bench))) throw new AssertionError("could not finish the miniature");
		ItemStack made = server.computeOnServer(s -> {
			ServerPlayer player = connection.getServerPlayer();
			for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
				if (player.getInventory().getItem(i).is(Main.MINIATURE_ITEM)) return player.getInventory().removeItemNoUpdate(i);
			}
			return ItemStack.EMPTY;
		});
		if (made.isEmpty()) throw new AssertionError("no miniature was handed over");
		return made;
	}
}
