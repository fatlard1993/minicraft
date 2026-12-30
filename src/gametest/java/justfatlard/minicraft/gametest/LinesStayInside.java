package justfatlard.minicraft.gametest;

import justfatlard.minicraft.ConstructScreen;
import justfatlard.minicraft.Looks;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Every line of the full-size window is drawn inside it, whatever the blocks are called, and a
 * name too long for its line is what is cut short, never how many are needed and carried.
 */
public final class LinesStayInside implements FabricClientGameTest {
	private static final int WIDTH = 280;
	private static final String LONGEST = "waxed_weathered_copper_golem_statue";

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));
			server.runCommand("gamemode survival @a");
			BlockPos stand = server.computeOnServer(s -> connection.getServerPlayer().blockPosition().east(4));
			BlockState longest = BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(LONGEST)).defaultBlockState();
			BlockPos at = Behaviours.site(server, connection, Looks.plain(Behaviours.mini(4, 4, List.of(new Behaviours.Cell(0, 0, 3, longest)))).toItem(), stand);
			server.runOnServer(s -> ConstructScreen.open(connection.getServerPlayer(), s.overworld(), at));
			context.waitTicks(10);

			List<String> wrong = context.computeOnClient(client -> {
				if (client.gui.screen() == null) throw new AssertionError("no screen is open");
				Map<?, ?> shown = (Map<?, ?>) field(field(client.gui.screen(), "components"), "componentIndex");
				int edge = (int) field(shown.get("frame"), "x") + WIDTH;
				List<String> found = new ArrayList<>();
				int measured = 0;
				for (Map.Entry<?, ?> part : shown.entrySet()) {
					Object text = part.getValue();
					if (!text.getClass().getSimpleName().equals("TextComponent")) continue;
					Object cut = field(text, "cachedLines");
					List<?> lines = cut == null ? List.of(field(text, "displayText")) : (List<?>) cut;
					for (Object line : lines) {
						int right = (int) field(text, "x") + client.font.width((String) line);
						if (right > edge) found.add(part.getKey() + " runs " + (right - edge) + " past the window's edge: " + line);
						if (!((String) line).isEmpty()) measured++;
					}
					if (part.getKey().equals("line0") && !String.valueOf(lines).contains("1 needed, 0 carried")) found.add("the material's line does not say how many: " + lines);
				}
				if (measured < 4) throw new AssertionError("only " + measured + " lines were found to measure");
				return found;
			});
			if (!wrong.isEmpty()) throw new AssertionError("the full-size window: " + wrong);
			context.setScreen(() -> null);
			context.waitTicks(5);
		}
		System.out.println("[minicraft test] PASSED LinesStayInside");
	}

	private static Object field(Object on, String name) {
		for (Class<?> in = on.getClass(); in != null; in = in.getSuperclass()) {
			try {
				Field field = in.getDeclaredField(name);
				field.setAccessible(true);
				return field.get(on);
			} catch (NoSuchFieldException above) {
				continue;
			} catch (IllegalAccessException e) {
				throw new AssertionError(e);
			}
		}
		throw new AssertionError(on.getClass() + " has no " + name + " now");
	}
}
