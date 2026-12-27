package justfatlard.minicraft.gametest;

import justfatlard.minicraft.dream.Reveries;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

import java.util.List;

/** The pieces judged ugly or pointless are not found again, and those judged good beside them still are. */
public final class CutPiecesStayCut implements FabricClientGameTest {
	private static final List<String> CUT = List.of("Tower", "Spire", "Lookout", "Statue", "Figure", "Idol", "Candelabra", "Orrery", "Telescope",
		"Rowboat", "Skeleton", "Fossil", "Curled Sleeper", "Raincloud", "Endless Stair", "Upside-down House", "Lone Door");
	private static final List<String> CUT_PIECES = List.of("abandoned_camp/camp/default/campsite_default_barrel_9", "abandoned_camp/camp/default/campsite_default_chest_15", "abandoned_camp/camp/old_growth_spruce_taiga/campsite_old_growth_spruce_taiga_1", "abandoned_camp/camp/snowy_taiga/campsite_snowy_taiga_4", "fossil/skull_3_coal", "fossil/skull_4", "fossil/spine_4_coal", "nether_fossils/fossil_13", "nether_fossils/fossil_7", "nether_fossils/fossil_9", "pillager_outpost/feature_cage1", "pillager_outpost/feature_cage2", "pillager_outpost/feature_logs", "pillager_outpost/feature_tent1", "pillager_outpost/feature_tent2", "trail_ruins/buildings/group_full_2", "trail_ruins/buildings/group_full_5", "trail_ruins/buildings/group_lower_2", "trail_ruins/buildings/group_upper_4", "trail_ruins/buildings/one_room_4", "underwater_ruin/brick_8", "underwater_ruin/mossy_5", "underwater_ruin/warm_6", "village/plains/houses/plains_accessory_1", "village/plains/houses/plains_animal_pen_1", "village/savanna/houses/savanna_animal_pen_2", "village/snowy/houses/snowy_animal_pen_2");
	private static final List<String> KEPT = List.of("abandoned_camp/camp/pale_garden/campsite_pale_garden_3", "abandoned_camp/tent/cherry_grove/tent_cherry_grove_3",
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
				List<String> cut = all.stream().filter(path -> CUT_PIECES.contains(path.replaceAll("^structure/|\\.nbt$", ""))).toList();
				if (!cut.isEmpty()) throw new AssertionError("dreamt again: " + cut);
				List<String> gone = KEPT.stream().filter(kept -> !all.contains("structure/" + kept + ".nbt")).toList();
				if (!gone.isEmpty()) throw new AssertionError("cut with the rest: " + gone);
				return all.size();
			});
			System.out.println("[minicraft-test] PASSED CutPiecesStayCut, " + pieces + " of the game's pieces left");
		}
	}
}
