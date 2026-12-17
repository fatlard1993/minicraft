package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Bench;
import justfatlard.minicraft.BenchBlockEntity;
import justfatlard.minicraft.Copying;
import justfatlard.minicraft.HatView;
import justfatlard.minicraft.Ledger;
import justfatlard.minicraft.Main;
import justfatlard.minicraft.Workshop;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * What a miniature worn on the head puts over its wearer's view, chosen on the bench: over a
 * carved pumpkin's own, which still keeps endermen calm; on one worn as nothing but shown worn by
 * hand; never on one not meant to be worn. Back onto the bench with it, onto a copy, kept when the
 * helmet under it is worn through, and saved with the bench. Every tint has its texture.
 */
public final class HatViews implements FabricClientGameTest {
	private static final int N = 2;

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

			// A carved pumpkin seen through clear: no blur, and still a disguise.
			ItemStack pumpkin = finish(server, connection, bench, plot, new ItemStack(Items.CARVED_PUMPKIN), HatView.NONE, false);
			if (overlay(pumpkin).isPresent()) wrong.add("a carved pumpkin seen through clear still has a view: " + overlay(pumpkin));
			wrong.addAll(server.computeOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				player.setItemSlot(EquipmentSlot.HEAD, pumpkin.copy());
				boolean bare = LivingEntity.PLAYER_NOT_WEARING_DISGUISE_ITEM.test(player);
				player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
				return bare ? List.of("worn as a carved pumpkin seen through clear, it no longer keeps endermen calm") : List.<String>of();
			}));
			// An enderman looked in the eye: not angered by a carved pumpkin seen through clear or a tint,
			// angered by an iron helmet, which shows the stare is really being asked.
			wrong.addAll(server.computeOnServer(s -> {
				ServerLevel level = s.overworld();
				ServerPlayer player = connection.getServerPlayer();
				net.minecraft.world.entity.monster.Enderman enderman = net.minecraft.world.entity.EntityTypes.ENDERMAN.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
				enderman.setNoAi(true);
				enderman.setPos(player.getX() + 4, player.getY(), player.getZ());
				level.addFreshEntity(enderman);
				player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, enderman.getEyePosition());
				ItemStack tintedPumpkin = Bench.made(justfatlard.minicraft.Looks.plain(stone()).withFunction(Optional.of(Items.CARVED_PUMPKIN)),
					new ItemStack(Items.CARVED_PUMPKIN), "tint_purple", s.registryAccess());
				ItemStack helmet = Bench.made(justfatlard.minicraft.Looks.plain(stone()).withFunction(Optional.of(Items.IRON_HELMET)),
					new ItemStack(Items.IRON_HELMET), HatView.NONE, s.registryAccess());
				List<String> out = new ArrayList<>();
				if (staredAt(enderman, player, pumpkin)) out.add("worn as a carved pumpkin seen through clear, it angered an enderman looked in the eye");
				if (staredAt(enderman, player, tintedPumpkin)) out.add("worn as a carved pumpkin seen through a tint, it angered an enderman looked in the eye");
				if (!staredAt(enderman, player, helmet)) out.add("worn as an iron helmet, it did not anger an enderman looked in the eye: the stare was not asked");
				player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
				enderman.discard();
				return out;
			}));

			// Back on the bench, the view comes back with it.
			wrong.addAll(server.computeOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				Ledger ledger = Ledger.get(s);
				ledger.setView(plot, HatView.FROST);
				List<String> out = new ArrayList<>();
				if (!Bench.edit(player, s.overworld(), bench, pumpkin.copy())) out.add("a miniature worn as a carved pumpkin would not go back on the bench");
				else if (!ledger.project(plot).view().equals(HatView.NONE)) out.add("back on the bench, the view is " + ledger.project(plot).view() + ", not clear as it was made");
				Workshop.clear(Workshop.level(s), plot, N);
				ledger.setFunction(plot, ItemStack.EMPTY);
				return out;
			}));

			// As worn, a carved pumpkin is its own view.
			ItemStack asWorn = server.computeOnServer(s -> Bench.made(justfatlard.minicraft.Looks.plain(stone()), new ItemStack(Items.CARVED_PUMPKIN), s.registryAccess()));
			if (!overlay(asWorn).equals(Optional.of(Identifier.withDefaultNamespace("misc/pumpkinblur")))) wrong.add("as worn, a carved pumpkin's view is " + overlay(asWorn));

			// Worn as nothing, shown worn by hand: on the head, with only the view.
			ItemStack tinted = finish(server, connection, bench, plot, ItemStack.EMPTY, "tint_red", true);
			Equippable red = tinted.get(DataComponents.EQUIPPABLE);
			if (red == null || red.slot() != EquipmentSlot.HEAD || !red.cameraOverlay().equals(Optional.of(Identifier.fromNamespaceAndPath(Main.MOD_ID, "misc/tint/red")))) {
				wrong.add("shown worn with a red tint, the miniature is not a hat seen through red: " + red);
			}
			// Back on a bench not showing it worn, it is shown worn again, with its view.
			wrong.addAll(server.computeOnServer(s -> {
				Ledger ledger = Ledger.get(s);
				ledger.setShowWorn(plot, false);
				ledger.setView(plot, HatView.AS_WORN);
				List<String> out = new ArrayList<>();
				if (!Bench.edit(connection.getServerPlayer(), s.overworld(), bench, tinted.copy())) out.add("a hat shown worn by hand would not go back on the bench");
				else if (!ledger.project(plot).showWornChosen() || !ledger.project(plot).view().equals("tint_red")) {
					out.add("back on the bench, a hat shown worn by hand is shown worn " + ledger.project(plot).showWornChosen() + " through " + ledger.project(plot).view());
				}
				Workshop.clear(Workshop.level(s), plot, N);
				return out;
			}));

			// Its copy is seen through the same.
			wrong.addAll(server.computeOnServer(s -> {
				Copying.Plan plan = Copying.plan(tinted).orElseThrow();
				ItemStack copy = Copying.copyOf(tinted, plan, Optional.empty(), s.registryAccess());
				return HatView.of(copy).equals("tint_red") && overlay(copy).equals(overlay(tinted)) ? List.<String>of() : List.of("the copy is seen through " + HatView.of(copy) + ", not the red tint");
			}));

			// Not meant to be worn: the view chosen is not put on it.
			ItemStack plain = finish(server, connection, bench, plot, ItemStack.EMPTY, "tint_blue", false);
			if (plain.has(DataComponents.EQUIPPABLE)) wrong.add("a miniature not shown worn was made a hat for the view chosen");

			// A helmet worn through leaves the view on the miniature.
			wrong.addAll(server.computeOnServer(s -> {
				ItemStack frosted = Bench.made(justfatlard.minicraft.Looks.plain(stone()).withFunction(Optional.of(Items.IRON_HELMET)),
					new ItemStack(Items.IRON_HELMET), HatView.FROST, s.registryAccess());
				frosted.hurtAndBreak(frosted.getMaxDamage(), s.overworld(), connection.getServerPlayer(), broken -> {});
				return !frosted.isEmpty() && overlay(frosted).equals(Optional.of(Identifier.withDefaultNamespace("misc/powder_snow_outline")))
					? List.<String>of() : List.of("worn through, the helmet took the frost with it: " + frosted.getComponentsPatch());
			}));

			// Saved with the bench.
			wrong.addAll(server.computeOnServer(s -> {
				Ledger ledger = Ledger.get(s);
				ledger.setView(plot, "tint_lime");
				Ledger again = Ledger.CODEC.parse(NbtOps.INSTANCE, Ledger.CODEC.encodeStart(NbtOps.INSTANCE, ledger).getOrThrow()).getOrThrow();
				return again.project(plot).view().equals("tint_lime") ? List.<String>of() : List.of("saved and loaded, the bench's view is " + again.project(plot).view());
			}));

			for (DyeColor dye : DyeColor.values()) {
				String path = "assets/" + Main.MOD_ID + "/textures/misc/tint/" + dye.getName() + ".png";
				if (HatViews.class.getClassLoader().getResource(path) == null) wrong.add("no texture for the " + dye.getName() + " tint");
			}

			if (!wrong.isEmpty()) throw new AssertionError(String.join("; ", wrong));
		}
		System.out.println("[minicraft-test] hat views passed");
	}

	/** Whether an enderman, asked as it asks itself, takes this player wearing this for staring at it. */
	private static boolean staredAt(net.minecraft.world.entity.monster.Enderman enderman, ServerPlayer player, ItemStack hat) {
		player.setItemSlot(EquipmentSlot.HEAD, hat.copy());
		try {
			java.lang.reflect.Method stare = net.minecraft.world.entity.monster.Enderman.class.getDeclaredMethod("isBeingStaredBy", net.minecraft.world.entity.player.Player.class);
			stare.setAccessible(true);
			return (boolean) stare.invoke(enderman, player);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("could not ask an enderman whether it is stared at", e);
		}
	}

	private static justfatlard.minicraft.Miniature stone() {
		return new justfatlard.minicraft.Miniature(N, N, List.of(Blocks.STONE.defaultBlockState()), new byte[] {1, 1, 0, 0, 0, 0, 0, 0});
	}

	private static Optional<Identifier> overlay(ItemStack stack) {
		Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
		return equippable == null ? Optional.empty() : equippable.cameraOverlay();
	}

	/** Two stones built, this in the functional slot, this view chosen, shown worn by hand or not, finished at the bench. */
	private static ItemStack finish(TestServerContext server, TestServerConnection connection, BlockPos bench, int plot, ItemStack function, String view, boolean showWorn) {
		server.runOnServer(s -> {
			Ledger ledger = Ledger.get(s);
			if (ledger.project(plot).n() == 0) ledger.setSize(plot, N);
			ledger.setView(plot, view);
			ledger.setShowWorn(plot, showWorn);
			ServerLevel workshop = Workshop.level(s);
			Workshop.prepare(workshop, plot, N);
			BlockPos box = Workshop.origin(plot);
			workshop.setBlock(box, Blocks.STONE.defaultBlockState(), 2);
			workshop.setBlock(box.east(), Blocks.STONE.defaultBlockState(), 2);
		});
		if (!function.isEmpty() && !server.computeOnServer(s -> Bench.putFunction(connection.getServerPlayer(), s.overworld(), bench, function.copy()))) {
			throw new AssertionError(function + " was refused in the functional slot");
		}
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
