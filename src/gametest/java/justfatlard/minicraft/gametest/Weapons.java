package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Bench;
import justfatlard.minicraft.BenchBlockEntity;
import justfatlard.minicraft.Functions;
import justfatlard.minicraft.Ledger;
import justfatlard.minicraft.Looks;
import justfatlard.minicraft.Main;
import justfatlard.minicraft.Outlines;
import justfatlard.minicraft.Visits;
import justfatlard.minicraft.Wielded;
import justfatlard.minicraft.Workshop;
import justfatlard.minicraft.WorkshopModel;
import justfatlard.minicraft.Worn;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * A sword or a spear in the functional slot, and the miniature, held, is that weapon: it strikes as
 * hard as the sword, sweeps as a sword does, carries a spear's charge and reach, wears as the
 * weapon and goes back as it was; an anvil and an enchanting table treat it as the weapon. It is
 * set down only when sneaking. In the box, the weapon's outline in the middle slice, gone where
 * something is built, and a figure holding the build.
 */
public final class Weapons implements FabricClientGameTest {
	private static final int N = 2;
	private static final int WORN = 30;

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

			check(Functions.refusal(new ItemStack(Items.IRON_SWORD)) == null, "an iron sword is refused in the functional slot", wrong);
			check(Functions.refusal(new ItemStack(Items.IRON_SPEAR)) == null, "an iron spear is refused in the functional slot", wrong);
			check(Functions.refusal(new ItemStack(Items.IRON_PICKAXE)) != null, "an iron pickaxe went in the functional slot", wrong);

			ItemStack edge = server.computeOnServer(Weapons::edge);
			ItemStack sword = finish(server, connection, bench, plot, edge, wrong);
			wrong.addAll(server.computeOnServer(s -> made(s, sword, plot)));

			// As hard as the sword it was made with: the same attack damage in hand (its enchantment is
			// checked with what it was made with), and a real swing hurting more than a bare hand. Not
			// two swings' losses compared: one swing can take a whole point less than another.
			double bySword = attackDamage(context, server, connection, edge.copy());
			double byMiniature = attackDamage(context, server, connection, sword.copy());
			check(bySword > 1 && byMiniature == bySword, "held, the miniature gives attack damage " + byMiniature + ", the sword " + bySword, wrong);
			float struck = strike(context, server, connection, sword.copy());
			check(struck > 1, "a full swing of the miniature took " + struck + " from a zombie, no more than a bare hand", wrong);
			check(sweeps(context, server, connection, sword.copy()), "a full swing of the miniature on the ground did not sweep as a sword does", wrong);

			ItemStack spear = server.computeOnServer(s -> Bench.made(Looks.of(sword).orElseThrow().withFunction(Optional.empty()), new ItemStack(Items.IRON_SPEAR), s.registryAccess()));
			for (var type : List.of(DataComponents.KINETIC_WEAPON, DataComponents.PIERCING_WEAPON, DataComponents.ATTACK_RANGE, DataComponents.ATTRIBUTE_MODIFIERS, DataComponents.MAX_DAMAGE, DataComponents.MINIMUM_ATTACK_CHARGE)) {
				check(java.util.Objects.equals(spear.get(type), Items.IRON_SPEAR.components().get(type)), "made with a spear, the miniature's " + type + " is not the spear's: " + spear.get(type), wrong);
			}

			check(Wielded.outline(Items.IRON_SPEAR).isPresent() && !java.util.Arrays.deepEquals(Wielded.outline(Items.IRON_SPEAR).get(), Wielded.outline(Items.IRON_SWORD).get()),
				"an iron spear has no outline of its own", wrong);

			// In the off hand, as a sword there: nothing to the swing. Read once the hands have settled.
			serverTicks(context, server, 2);
			double bare = server.computeOnServer(s -> connection.getServerPlayer().getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE));
			server.runOnServer(s -> connection.getServerPlayer().setItemInHand(InteractionHand.OFF_HAND, sword.copy()));
			serverTicks(context, server, 2);
			double offHand = server.computeOnServer(s -> connection.getServerPlayer().getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE));
			server.runOnServer(s -> connection.getServerPlayer().setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY));
			check(offHand == bare, "a miniature sword in the off hand gave attack damage " + offHand + ", not the bare " + bare, wrong);

			wrong.addAll(server.computeOnServer(s -> copied(s, plot, sword)));
			wrong.addAll(server.computeOnServer(s -> backOnTheBench(s, connection.getServerPlayer(), bench, plot, sword.copy())));
			wrong.addAll(hatThenSword(server, connection, bench, plot, edge));
			wrong.addAll(server.computeOnServer(s -> setDown(s, connection.getServerPlayer(), sword.copy())));
			wrong.addAll(server.computeOnServer(s -> placedAndBroken(s, connection.getServerPlayer(), sword)));
			wrong.addAll(server.computeOnServer(s -> brokenDown(s, connection.getServerPlayer(), bench, sword.copy())));
			wrong.addAll(server.computeOnServer(s -> enchanted(s, connection.getServerPlayer(), sword)));
			wrong.addAll(server.computeOnServer(s -> wornThrough(s, connection.getServerPlayer(), sword.copy())));
			wrong.addAll(inTheBox(context, server, connection, plot));

			if (!wrong.isEmpty()) throw new AssertionError(String.join("; ", wrong));
		}
		System.out.println("[minicraft-test] weapons passed");
	}

	/** An iron sword called Edge, worn a little, with Sharpness III. */
	private static ItemStack edge(MinecraftServer server) {
		ItemStack sword = new ItemStack(Items.IRON_SWORD);
		sword.set(DataComponents.CUSTOM_NAME, Component.literal("Edge"));
		sword.setDamageValue(WORN);
		sword.enchant(enchantment(server, Enchantments.SHARPNESS), 3);
		return sword;
	}

	private static Holder<Enchantment> enchantment(MinecraftServer server, net.minecraft.resources.ResourceKey<Enchantment> key) {
		return server.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(key);
	}

	private static boolean isEdge(MinecraftServer server, ItemStack stack, int damage) {
		return stack.is(Items.IRON_SWORD) && stack.getHoverName().getString().equals("Edge") && stack.getDamageValue() == damage
			&& EnchantmentHelper.getItemEnchantmentLevel(enchantment(server, Enchantments.SHARPNESS), stack) == 3;
	}

	/** Made with Edge: the sword's damage and speed, durability, wear and enchantment, Edge spent. */
	private static List<String> made(MinecraftServer server, ItemStack sword, int plot) {
		List<String> wrong = new ArrayList<>();
		for (var type : List.of(DataComponents.WEAPON, DataComponents.TOOL, DataComponents.ATTRIBUTE_MODIFIERS, DataComponents.MAX_DAMAGE, DataComponents.REPAIRABLE, DataComponents.ENCHANTABLE)) {
			check(java.util.Objects.equals(sword.get(type), Items.IRON_SWORD.components().get(type)), "made with a sword, the miniature's " + type + " is not the sword's: " + sword.get(type), wrong);
		}
		check(sword.getDamageValue() == WORN, "the miniature is worn " + sword.getDamageValue() + ", not the sword's " + WORN, wrong);
		check(EnchantmentHelper.getItemEnchantmentLevel(enchantment(server, Enchantments.SHARPNESS), sword) == 3, "the miniature lost the sword's Sharpness III", wrong);
		check(!sword.has(DataComponents.EQUIPPABLE), "made with a sword, the miniature can be worn: " + sword.get(DataComponents.EQUIPPABLE), wrong);
		check(Looks.of(sword).orElseThrow().wielded(), "the miniature does not say it is held as a weapon", wrong);
		check(Ledger.get(server).project(plot).function().isEmpty(), "the sword was not spent on the miniature", wrong);
		check(Worn.countsAs(sword).stream().anyMatch(as -> as.is(Items.IRON_SWORD)), "the miniature does not count as an iron sword", wrong);
		return wrong;
	}

	/**
	 * Waits until the server itself has ticked this often, so what was put in a hand is in the
	 * player's attributes: the client's ticks are no measure of the server's on a busy machine.
	 */
	static void serverTicks(ClientGameTestContext context, TestServerContext server, int ticks) {
		int until = server.computeOnServer(MinecraftServer::getTickCount) + ticks;
		for (int i = 0; i < 400 && server.computeOnServer(MinecraftServer::getTickCount) < until; i++) context.waitTick();
	}

	/**
	 * A fully charged swing, standing still on the ground and not sprinting: the swing a sweep and a
	 * sword's full damage ask for, set rather than waited for, since how charged, how still and how
	 * grounded the player is on the server follows the client's packets, not the test's waits.
	 */
	static void swing(ServerPlayer player, net.minecraft.world.entity.Entity target) {
		((justfatlard.pandorical.mixin.AttackChargeAccessor) player).pandorical$setAttackStrengthTicker(100);
		player.setOnGround(true);
		player.resetFallDistance();
		player.setSprinting(false);
		player.setKnownMovement(Vec3.ZERO);
		player.attack(target);
	}

	/** The player's attack damage with this in the main hand, once the hand has settled. */
	private static double attackDamage(ClientGameTestContext context, TestServerContext server, TestServerConnection connection, ItemStack weapon) {
		server.runOnServer(s -> connection.getServerPlayer().setItemInHand(InteractionHand.MAIN_HAND, weapon));
		serverTicks(context, server, 2);
		double damage = server.computeOnServer(s -> connection.getServerPlayer().getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE));
		server.runOnServer(s -> connection.getServerPlayer().setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY));
		serverTicks(context, server, 2);
		return damage;
	}

	/** The health a fresh zombie loses to one full swing of this, by the player. */
	private static float strike(ClientGameTestContext context, TestServerContext server, TestServerConnection connection, ItemStack weapon) {
		Zombie[] target = new Zombie[1];
		server.runOnServer(s -> {
			ServerPlayer player = connection.getServerPlayer();
			player.setItemInHand(InteractionHand.MAIN_HAND, weapon);
			target[0] = zombie(s.overworld(), player.position().add(0, 0, 2));
		});
		serverTicks(context, server, 2);
		return server.computeOnServer(s -> {
			float before = target[0].getHealth();
			swing(connection.getServerPlayer(), target[0]);
			float lost = before - target[0].getHealth();
			target[0].discard();
			connection.getServerPlayer().setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			return lost;
		});
	}

	/** Whether a full swing on the ground at one zombie also hurts another beside it. */
	private static boolean sweeps(ClientGameTestContext context, TestServerContext server, TestServerConnection connection, ItemStack weapon) {
		Zombie[] targets = new Zombie[2];
		server.runOnServer(s -> {
			ServerPlayer player = connection.getServerPlayer();
			player.setItemInHand(InteractionHand.MAIN_HAND, weapon);
			targets[0] = zombie(s.overworld(), player.position().add(0, 0, 2));
			targets[1] = zombie(s.overworld(), player.position().add(1, 0, 2));
		});
		serverTicks(context, server, 2);
		return server.computeOnServer(s -> {
			float beside = targets[1].getHealth();
			swing(connection.getServerPlayer(), targets[0]);
			boolean swept = targets[1].getHealth() < beside;
			for (Zombie zombie : targets) zombie.discard();
			connection.getServerPlayer().setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			return swept;
		});
	}

	private static Zombie zombie(ServerLevel level, Vec3 at) {
		Zombie zombie = EntityTypes.ZOMBIE.create(level, EntitySpawnReason.COMMAND);
		zombie.setNoAi(true);
		// Kept from burning in the daylight: for a moment after each burn a zombie takes only what a
		// hit has over the burn, which would make one swing's loss a point short of another's.
		zombie.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE, net.minecraft.world.effect.MobEffectInstance.INFINITE_DURATION));
		zombie.snapTo(at.x, at.y, at.z, 0, 0);
		level.addFreshEntity(zombie);
		return zombie;
	}

	/** Used on a block it is the weapon's: set down only when sneaking. */
	private static List<String> setDown(MinecraftServer server, ServerPlayer player, ItemStack sword) {
		List<String> wrong = new ArrayList<>();
		ServerLevel level = server.overworld();
		BlockPos floor = player.blockPosition().west(3).below();
		level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
		level.setBlockAndUpdate(floor.above(), Blocks.AIR.defaultBlockState());
		BlockHitResult top = new BlockHitResult(Vec3.atCenterOf(floor).add(0, 0.5, 0), Direction.UP, floor, false);
		player.setItemInHand(InteractionHand.MAIN_HAND, sword.copy());
		player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND, top);
		check(level.getBlockState(floor.above()).isAir(), "used on a block without sneaking, the miniature sword was set down", wrong);
		player.setShiftKeyDown(true);
		player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND, top);
		player.setShiftKeyDown(false);
		check(level.getBlockState(floor.above()).is(Main.MINIATURE), "used on a block sneaking, the miniature sword was not set down", wrong);
		level.removeBlock(floor.above(), false);
		player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		return wrong;
	}

	/** Placed and broken, the miniature comes back held as Edge, wear and all. */
	private static List<String> placedAndBroken(MinecraftServer server, ServerPlayer player, ItemStack sword) {
		ServerLevel level = server.overworld();
		BlockPos at = player.blockPosition().west(3);
		level.setBlockAndUpdate(at, Main.MINIATURE.defaultBlockState());
		var entity = level.getBlockEntity(at);
		entity.applyComponentsFromItemStack(sword);
		entity.setChanged();
		List<ItemStack> drops = Block.getDrops(level.getBlockState(at), level, at, entity, player, ItemStack.EMPTY);
		level.removeBlock(at, false);
		ItemStack back = drops.stream().filter(stack -> stack.is(Main.MINIATURE_ITEM)).findFirst().orElse(ItemStack.EMPTY);
		if (back.isEmpty()) return List.of("a placed miniature sword dropped no miniature");
		List<String> wrong = new ArrayList<>();
		check(back.has(DataComponents.WEAPON) && back.getDamageValue() == WORN, "placed and broken, the miniature lost the sword it is held as: " + back.getComponentsPatch(), wrong);
		check(isEdge(server, Worn.worn(back, server.registryAccess()), WORN), "placed and broken, the miniature no longer holds Edge", wrong);
		return wrong;
	}

	/** Broken down at the bench, Edge comes back as it went in. */
	private static List<String> brokenDown(MinecraftServer server, ServerPlayer player, BlockPos bench, ItemStack sword) {
		player.getInventory().clearContent();
		player.setItemInHand(InteractionHand.MAIN_HAND, sword);
		if (!Bench.salvage(player, server.overworld(), bench, player.getMainHandItem())) return List.of("a miniature sword would not break down");
		boolean back = false;
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) back |= isEdge(server, player.getInventory().getItem(i), WORN);
		player.getInventory().clearContent();
		return back ? List.of() : List.of("broken down, the miniature sword did not give Edge back with its name, wear and enchantment");
	}

	/** An anvil puts a sword's enchantment on it from a book, and an enchanting table offers a sword's. */
	private static List<String> enchanted(MinecraftServer server, ServerPlayer player, ItemStack sword) {
		List<String> wrong = new ArrayList<>();
		player.experienceLevel = 30;
		Holder<Enchantment> smite = enchantment(server, Enchantments.SMITE);
		Holder<Enchantment> looting = enchantment(server, Enchantments.LOOTING);
		net.minecraft.world.inventory.AnvilMenu anvil = new net.minecraft.world.inventory.AnvilMenu(0, player.getInventory());
		anvil.getSlot(0).set(sword.copy());
		anvil.getSlot(1).set(EnchantmentHelper.createBook(new EnchantmentInstance(looting, 1)));
		anvil.createResult();
		check(EnchantmentHelper.getItemEnchantmentLevel(looting, anvil.getSlot(2).getItem()) == 1, "an anvil did not put looting on a miniature sword", wrong);
		anvil.getSlot(0).set(ItemStack.EMPTY);
		anvil.getSlot(1).set(ItemStack.EMPTY);

		ItemStack plain = Bench.made(Looks.of(sword).orElseThrow().withFunction(Optional.empty()), new ItemStack(Items.IRON_SWORD), server.registryAccess());
		var offered = server.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
			.get(net.minecraft.tags.EnchantmentTags.IN_ENCHANTING_TABLE).orElseThrow().stream();
		List<EnchantmentInstance> table = EnchantmentHelper.getAvailableEnchantmentResults(30, plain, offered);
		check(table.stream().anyMatch(instance -> instance.enchantment().equals(smite)), "an enchanting table offers a miniature sword no smite: " + table, wrong);
		return wrong;
	}

	/** A copy needs an iron sword in the slot, not another sword, and is held as the one spent, as worn as it is. */
	private static List<String> copied(MinecraftServer server, int plot, ItemStack sword) {
		List<String> wrong = new ArrayList<>();
		Ledger ledger = Ledger.get(server);
		justfatlard.minicraft.Copying.Plan plan = justfatlard.minicraft.Copying.plan(sword).orElseThrow();
		check(plan.needs().equals(Optional.of(Items.IRON_SWORD)), "a copy of a miniature held as an iron sword does not need one: " + plan.needs(), wrong);
		if (ledger.project(plot).n() == 0) ledger.setSize(plot, N);
		ledger.change(plot, Items.STONE, (long) N * N * N);
		ledger.setFunction(plot, new ItemStack(Items.DIAMOND_SWORD));
		var refused = justfatlard.minicraft.Copying.offer(ledger.project(plot), Optional.of(plan));
		check(refused.function().isEmpty() && refused.why() == justfatlard.minicraft.Copying.Why.NEEDS_FUNCTION,
			"a diamond sword in the slot was not refused for a copy held as an iron sword as needing one: " + refused.why(), wrong);
		ItemStack spare = new ItemStack(Items.IRON_SWORD);
		spare.setDamageValue(50);
		ledger.setFunction(plot, spare);
		Optional<ItemStack> function = justfatlard.minicraft.Copying.offer(ledger.project(plot), Optional.of(plan)).function();
		if (function.isEmpty()) {
			wrong.add("an iron sword in the slot does not serve for a copy held as an iron sword");
		} else {
			ItemStack copy = justfatlard.minicraft.Copying.copyOf(sword, plan, function, server.registryAccess());
			check(copy.has(DataComponents.WEAPON) && copy.getDamageValue() == 50 && EnchantmentHelper.getItemEnchantmentLevel(enchantment(server, Enchantments.SHARPNESS), copy) == 0,
				"the copy is not held as the sword spent on it: " + copy.getComponentsPatch(), wrong);
		}
		ledger.setFunction(plot, ItemStack.EMPTY);
		return wrong;
	}

	/** On the bench to be worked on again, Edge is back in the functional slot, as worn as it was. */
	private static List<String> backOnTheBench(MinecraftServer server, ServerPlayer player, BlockPos bench, int plot, ItemStack sword) {
		player.getInventory().clearContent();
		if (!Bench.edit(player, server.overworld(), bench, sword)) return List.of("a miniature sword would not go back on the bench");
		Ledger ledger = Ledger.get(server);
		ItemStack slot = ledger.project(plot).function();
		List<String> wrong = new ArrayList<>();
		check(isEdge(server, slot, WORN), "back on the bench, the functional slot holds " + slot + ", not Edge as it was", wrong);
		Workshop.clear(Workshop.level(server), plot, N);
		ledger.setFunction(plot, ItemStack.EMPTY);
		return wrong;
	}

	/** A bench asked to show a hat, with a view chosen, given a sword instead: the sword it is, and no hat, no view. */
	private static List<String> hatThenSword(TestServerContext server, TestServerConnection connection, BlockPos bench, int plot, ItemStack edge) {
		server.runOnServer(s -> {
			Ledger.get(s).setShowWorn(plot, true);
			Ledger.get(s).setView(plot, "frost");
		});
		List<String> wrong = new ArrayList<>();
		ItemStack made = finish(server, connection, bench, plot, edge, wrong);
		check(!made.has(DataComponents.EQUIPPABLE), "asked to show a hat and given a sword, the miniature can be worn: " + made.get(DataComponents.EQUIPPABLE), wrong);
		check(justfatlard.minicraft.HatView.of(made).equals(justfatlard.minicraft.HatView.AS_WORN), "a miniature sword carries a hat's view: " + justfatlard.minicraft.HatView.of(made), wrong);
		check(made.has(DataComponents.WEAPON), "asked to show a hat and given a sword, the miniature is no sword", wrong);
		server.runOnServer(s -> {
			Ledger.get(s).setShowWorn(plot, false);
			Ledger.get(s).setView(plot, justfatlard.minicraft.HatView.AS_WORN);
		});
		return wrong;
	}

	/** Worn through: the sword goes, the miniature stays, held as nothing. */
	private static List<String> wornThrough(MinecraftServer server, ServerPlayer player, ItemStack sword) {
		sword.hurtAndBreak(sword.getMaxDamage(), server.overworld(), player, broken -> {});
		if (sword.isEmpty()) return List.of("worn through, the miniature went with the sword");
		List<String> wrong = new ArrayList<>();
		check(!sword.has(DataComponents.WEAPON) && !sword.has(DataComponents.MAX_DAMAGE), "worn through, the miniature still fights as the sword: " + sword.getComponentsPatch(), wrong);
		check(Looks.of(sword).orElseThrow().function().isEmpty(), "worn through, the miniature still says it is held as " + Looks.of(sword).orElseThrow().function(), wrong);
		check(Worn.worn(sword, server.registryAccess()).isEmpty(), "worn through, the miniature still holds the sword", wrong);
		return wrong;
	}

	/**
	 * In a sixteen-wide box with an iron sword in the slot: the sword's outline in the middle slice,
	 * a pane for each of its cells; a block built in one takes its pane away; a figure holds the build
	 * made as the sword; out of the box, the outline goes.
	 */
	private static List<String> inTheBox(ClientGameTestContext context, TestServerContext server, TestServerConnection connection, int plot) {
		List<String> wrong = new ArrayList<>();
		int n = 16;
		int[][] art = Wielded.outline(Items.IRON_SWORD).orElseThrow();
		int cells = 0;
		BlockPos someCell = null;
		for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
			if (Outlines.cell(art, n, x, y) >= 0) {
				cells++;
				if (someCell == null) someCell = new BlockPos(x, y, n / 2);
			}
		}
		BlockPos built = someCell;
		server.runOnServer(s -> {
			Ledger ledger = Ledger.get(s);
			Workshop.clear(Workshop.level(s), plot, ledger.project(plot).n());
			ledger.setSize(plot, n);
			Workshop.prepare(Workshop.level(s), plot, n);
			ledger.setFunction(plot, new ItemStack(Items.IRON_SWORD));
		});
		if (!server.computeOnServer(s -> Visits.enter(connection.getServerPlayer(), plot))) return List.of("could not step into the box");
		int expected = cells;
		check(settles(context, server, s -> Outlines.panesOf(plot).size() == expected),
			"with an iron sword in the slot, the box shows " + server.computeOnServer(s -> Outlines.panesOf(plot).size()) + " panes of outline, not the sword's " + expected, wrong);
		check(server.computeOnServer(s -> Outlines.panesOf(plot).keySet().stream().allMatch(at -> at.getZ() == Workshop.origin(plot).getZ() + n / 2)),
			"the outline is not in the box's middle slice", wrong);
		server.runOnServer(s -> Workshop.level(s).setBlockAndUpdate(Workshop.origin(plot).offset(built), Blocks.STONE.defaultBlockState()));
		check(settles(context, server, s -> Outlines.panesOf(plot).size() == expected - 1 && !Outlines.panesOf(plot).containsKey(Workshop.origin(plot).offset(built))),
			"a block built over the outline left its pane showing", wrong);
		check(settles(context, server, s -> WorkshopModel.figureOf(plot)
				.filter(body -> body.getItemBySlot(EquipmentSlot.MAINHAND).has(DataComponents.WEAPON) && body.getItemBySlot(EquipmentSlot.HEAD).isEmpty()).isPresent()),
			"with a sword in the slot, no figure beside the box holds the build as a sword", wrong);
		server.runOnServer(s -> Visits.leave(connection.getServerPlayer()));
		check(settles(context, server, s -> Outlines.panesOf(plot).isEmpty()), "out of the box, its outline still shows", wrong);
		server.runOnServer(s -> {
			Ledger ledger = Ledger.get(s);
			Workshop.clear(Workshop.level(s), plot, n);
			ledger.setFunction(plot, ItemStack.EMPTY);
		});
		return wrong;
	}

	private static boolean settles(ClientGameTestContext context, TestServerContext server, Function<MinecraftServer, Boolean> holds) {
		for (int tries = 0; tries < 10; tries++) {
			context.waitTicks(5);
			if (server.computeOnServer(holds::apply)) return true;
		}
		return false;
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
			workshop.setBlock(box.above(), Blocks.STONE.defaultBlockState(), 2);
		});
		if (!server.computeOnServer(s -> Bench.putFunction(connection.getServerPlayer(), s.overworld(), bench, function.copy()))) wrong.add("a sword was refused in the functional slot");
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
