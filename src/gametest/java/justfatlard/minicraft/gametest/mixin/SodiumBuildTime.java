package justfatlard.minicraft.gametest.mixin;

import justfatlard.minicraft.gametest.CrowdCost;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** As {@link ChunkBuildTime}, where Sodium builds the sections instead. */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.compile.tasks.ChunkBuilderMeshingTask", remap = false)
public abstract class SodiumBuildTime {
	@Unique
	private static final String EXECUTE = "execute(Lnet/caffeinemc/mods/sodium/client/render/chunk/compile/ChunkBuildContext;Lnet/caffeinemc/mods/sodium/client/util/task/CancellationToken;)Lnet/caffeinemc/mods/sodium/client/render/chunk/compile/ChunkBuildOutput;";
	@Unique
	private long minicraft$from;

	@Inject(method = EXECUTE, at = @At("HEAD"), remap = false)
	private void minicraft$begin(CallbackInfoReturnable<?> built) {
		minicraft$from = System.nanoTime();
	}

	@Inject(method = EXECUTE, at = @At("RETURN"), remap = false)
	private void minicraft$end(CallbackInfoReturnable<?> built) {
		CrowdCost.built(System.nanoTime() - minicraft$from);
	}
}
