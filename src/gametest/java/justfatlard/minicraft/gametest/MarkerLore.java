package justfatlard.minicraft.gametest;

import java.util.List;
import java.util.stream.Collectors;

import justfatlard.minicraft.Visits;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;

/**
 * The handle stick's lore reads as prose once the game wraps it: the tooltip word-wraps every line at
 * 170 pixels, so lore broken by hand into short lines comes out as a ragged column of half lines. Its
 * lines, wrapped as the tooltip wraps them, take no more lines than the same words flowed as one.
 */
public final class MarkerLore implements FabricClientGameTest {
	private static final int TOOLTIP_WIDTH = 170;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!FabricLoader.getInstance().isModLoaded("minicraft-justfatlard")) {
			throw new AssertionError("minicraft-justfatlard is not loaded: the test is testing nothing");
		}
		int[] counts = context.computeOnClient(client -> {
			List<Component> lore = Visits.markerItem().get(DataComponents.LORE).lines();
			int shown = 0;
			for (Component line : lore) shown += client.font.split(line, TOOLTIP_WIDTH).size();
			String flowed = lore.stream().map(Component::getString).collect(Collectors.joining(" "));
			return new int[] {shown, client.font.split(Component.literal(flowed), TOOLTIP_WIDTH).size(), lore.size()};
		});
		if (counts[0] > counts[1]) {
			throw new AssertionError("the handle stick's " + counts[2] + " lore lines wrap to " + counts[0]
				+ " tooltip lines, where the same words flowed take " + counts[1]);
		}
		System.out.println("[minicraft-test] marker lore passed");
	}
}
