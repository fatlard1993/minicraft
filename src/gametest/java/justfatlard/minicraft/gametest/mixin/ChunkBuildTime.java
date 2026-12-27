package justfatlard.minicraft.gametest.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.VertexSorting;
import justfatlard.minicraft.gametest.CrowdCost;
import net.minecraft.client.renderer.SectionBufferBuilderPack;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.core.SectionPos;
import org.spongepowered.asm.mixin.Mixin;

/** Times each section of a chunk as it is built, for {@link CrowdCost}. */
@Mixin(SectionCompiler.class)
public abstract class ChunkBuildTime {
	@WrapMethod(method = "compile")
	private SectionCompiler.Results minicraft$time(SectionPos pos, RenderSectionRegion region, VertexSorting sorting, SectionBufferBuilderPack builders, Operation<SectionCompiler.Results> compile) {
		long from = System.nanoTime();
		SectionCompiler.Results results = compile.call(pos, region, sorting, builders);
		CrowdCost.built(System.nanoTime() - from);
		return results;
	}
}
