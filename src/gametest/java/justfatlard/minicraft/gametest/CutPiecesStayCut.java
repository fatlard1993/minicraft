package justfatlard.minicraft.gametest;

import justfatlard.minicraft.dream.Reveries;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

import java.util.List;
import java.util.regex.Pattern;

/** The pieces judged ugly or pointless are not found again, and those judged good beside them still are. */
public final class CutPiecesStayCut implements FabricClientGameTest {
	private static final List<String> CUT = List.of("Tower", "Spire", "Lookout", "Statue", "Figure", "Idol", "Candelabra", "Orrery", "Telescope",
		"Rowboat", "Skeleton", "Fossil", "Curled Sleeper", "Raincloud", "Endless Stair", "Upside-down House", "Lone Door");
	private static final Pattern CUT_PIECES = Pattern.compile(".*(pillager_outpost/|trail_ruins/|_accessory_|_animal_pen_|fossil/skull|_coal|"
		+ "campsite_(?!(pale_garden_3|swamp_2)\\.)|nether_fossils/fossil_(7|9|13)\\.|underwater_ruin/(brick_8|warm_|mossy_)).*");
	private static final List<String> KEPT = List.of("abandoned_camp/camp/pale_garden/campsite_pale_garden_3", "abandoned_camp/camp/swamp/campsite_swamp_2", "abandoned_camp/tent/cherry_grove/tent_cherry_grove_3",
		"desert_well/well", "fossil/spine_4", "fossil/spine_2", "igloo/top", "nether_fossils/fossil_11", "nether_fossils/fossil_14",
		"ruined_portal/portal_3", "ruined_portal/giant_portal_3", "underwater_ruin/big_warm_4", "underwater_ruin/brick_6",
		"village/desert/houses/desert_small_house_2", "village/desert/town_centers/desert_meeting_point_3", "village/plains/houses/plains_medium_house_2",
		"village/savanna/houses/savanna_library_1", "village/snowy/houses/snowy_small_house_8", "village/taiga/houses/taiga_armorer_2");

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!"full".equals(System.getProperty("pandorical.test.level", "smoke"))) return;
		List<String> back = Reveries.names().stream().filter(CUT::contains).toList();
		if (!back.isEmpty()) throw new AssertionError("made again: " + back);
		try (var world = context.worldBuilder().create()) {
			int pieces = world.getServer().computeOnServer(server -> {
				List<String> all = Reveries.gamePieces(server).stream().map(id -> id.getPath()).toList();
				List<String> cut = all.stream().filter(path -> CUT_PIECES.matcher(path).matches()).toList();
				if (!cut.isEmpty()) throw new AssertionError("dreamt again: " + cut);
				List<String> gone = KEPT.stream().filter(kept -> !all.contains("structure/" + kept + ".nbt")).toList();
				if (!gone.isEmpty()) throw new AssertionError("cut with the rest: " + gone);
				return all.size();
			});
			System.out.println("[minicraft-test] PASSED CutPiecesStayCut, " + pieces + " of the game's pieces left");
		}
	}
}
