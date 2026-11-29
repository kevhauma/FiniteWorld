package io.github.kevhauma.finiteworld.edge;

import io.github.kevhauma.finiteworld.IslandShape;

import java.util.Optional;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.Interval;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunctions;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.DfRewriteRule;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.densityfunction.ScopedDensityBuffer;

/**
 * {@code finiteworld:edge}: pushes {@code input} (continentalness) into the ocean range near and past the island's outline
 * ({@link IslandShape}, inline: {@code radius}, or {@code shape} with its sizes).
 * The fade band is {@code band} wide on flat terrain and {@code narrow_band} under peaks (from {@code erosion} and
 * {@code ridges}), and moves inward by up to {@code outline_depth} where the {@code outline} noise is high.
 * The extra fields are optional, so a node with only {@code input}, {@code radius} and {@code band} is the fixed circle of EDGE-1.
 */
public record EdgeDensityFunction(
	DensityFunction input, IslandShape shape, float band, float narrowBand, DensityFunction outline, float outlineDepth, DensityFunction erosion, DensityFunction ridges
) implements DensityFunction {
	public static final MapCodec<EdgeDensityFunction> CODEC = RecordCodecBuilder.<EdgeDensityFunction>mapCodec(
			i -> i.group(
					DensityFunction.CODEC.fieldOf("input").forGetter(EdgeDensityFunction::input),
					IslandShape.CODEC.forGetter(EdgeDensityFunction::shape),
					ExtraCodecs.POSITIVE_FLOAT.fieldOf("band").forGetter(EdgeDensityFunction::band),
					ExtraCodecs.POSITIVE_FLOAT.optionalFieldOf("narrow_band").forGetter(e -> e.narrowBand == e.band ? Optional.empty() : Optional.of(e.narrowBand)),
					DensityFunction.CODEC.optionalFieldOf("outline", DensityFunctions.zero()).forGetter(EdgeDensityFunction::outline),
					Codec.floatRange(0.0F, Float.MAX_VALUE).optionalFieldOf("outline_depth", 0.0F).forGetter(EdgeDensityFunction::outlineDepth),
					DensityFunction.CODEC.optionalFieldOf("erosion", DensityFunctions.zero()).forGetter(EdgeDensityFunction::erosion),
					DensityFunction.CODEC.optionalFieldOf("ridges", DensityFunctions.zero()).forGetter(EdgeDensityFunction::ridges)
				)
				.apply(i, (input, shape, band, narrow, outline, depth, erosion, ridges) ->
					new EdgeDensityFunction(input, shape, band, narrow.orElse(band), outline, depth, erosion, ridges))
		)
		.validate(edge -> edge.narrowBand > edge.band
			? DataResult.error(() -> "narrow_band (" + edge.narrowBand + ") must not exceed band (" + edge.band + ")")
			: edge.band + edge.outlineDepth > edge.shape.minSize()
			? DataResult.error(() -> "band plus outline_depth (" + (edge.band + edge.outlineDepth) + ") must not exceed the smallest size (" + edge.shape.minSize() + ")")
			: DataResult.success(edge));

	public EdgeDensityFunction withShape(IslandShape shape) {
		return new EdgeDensityFunction(this.input, shape, this.band, this.narrowBand, this.outline, this.outlineDepth, this.erosion, this.ridges);
	}

	@Override
	public DensitySampler compileSampler(final DensityFunction.CompileContext context) {
		return new Sampler(this.input.compileSampler(context), this.outline.compileSampler(context), this.erosion.compileSampler(context),
			this.ridges.compileSampler(context), this.shape, this.band, this.narrowBand, this.outlineDepth);
	}

	@Override
	public DensityFunction rewriteChildren(final DfRewriteRule rule) {
		DensityFunction input = rule.rewrite(this.input);
		DensityFunction outline = rule.rewrite(this.outline);
		DensityFunction erosion = rule.rewrite(this.erosion);
		DensityFunction ridges = rule.rewrite(this.ridges);
		return input == this.input && outline == this.outline && erosion == this.erosion && ridges == this.ridges
			? this
			: new EdgeDensityFunction(input, this.shape, this.band, this.narrowBand, outline, this.outlineDepth, erosion, ridges);
	}

	@Override
	public Interval range() {
		Interval in = this.input.range();
		return Interval.encapsulating(in, Interval.mapMonotonic(in, EdgeFalloff::ocean));
	}

	@Override
	public @DensityFunction.Axes int domainAxes() {
		return this.input.domainAxes() | this.outline.domainAxes() | this.erosion.domainAxes() | this.ridges.domainAxes() | AXIS_X | AXIS_Z;
	}

	@Override
	public MapCodec<EdgeDensityFunction> codec() {
		return CODEC;
	}

	private record Sampler(
		DensitySampler input, DensitySampler outline, DensitySampler erosion, DensitySampler ridges, IslandShape shape, float band, float narrowBand, float outlineDepth
	) implements DensitySampler {
		@Override
		public void sampleVolume(final SamplerContext context, final DensityBuffer outputBuffer, final DensityVolume volume) {
			this.input.sampleVolume(context, outputBuffer, volume);
			// Most volumes lie wholly inside the innermost band edge, where nothing changes; skip the extra noises there.
			// The column farthest from both axes is the volume's least inland one (see IslandShape).
			double farX = Math.max(Math.abs(volume.blockX(0)), Math.abs(volume.blockX(volume.sizeX() - 1)));
			double farZ = Math.max(Math.abs(volume.blockZ(0)), Math.abs(volume.blockZ(volume.sizeZ() - 1)));
			if (this.shape.inland(farX, farZ) >= this.band + this.outlineDepth) {
				return;
			}

			try (ScopedDensityBuffer outline = context.acquireBuffer(volume);
				ScopedDensityBuffer erosion = context.acquireBuffer(volume);
				ScopedDensityBuffer ridges = context.acquireBuffer(volume)) {
				this.outline.sampleVolume(context, outline, volume);
				this.erosion.sampleVolume(context, erosion, volume);
				this.ridges.sampleVolume(context, ridges, volume);
				int index = 0;

				for (int z = 0; z < volume.sizeZ(); z++) {
					double blockZ = volume.blockZ(z);

					for (int x = 0; x < volume.sizeX(); x++) {
						double blockX = volume.blockX(x);
						double inland = this.shape.inland(blockX, blockZ);

						for (int y = 0; y < volume.sizeY(); y++, index++) {
							outputBuffer.set(index, this.apply(outputBuffer.get(index), inland, outline.get(index), erosion.get(index), ridges.get(index)));
						}
					}
				}
			}
		}

		@Override
		public float sampleValue(final SamplerContext context, final int blockX, final int blockY, final int blockZ) {
			double inland = this.shape.inland(blockX, blockZ);
			float value = this.input.sampleValue(context, blockX, blockY, blockZ);
			if (inland >= this.band + this.outlineDepth) {
				return value;
			}
			return this.apply(value, inland, this.outline.sampleValue(context, blockX, blockY, blockZ),
				this.erosion.sampleValue(context, blockX, blockY, blockZ), this.ridges.sampleValue(context, blockX, blockY, blockZ));
		}

		private float apply(float continentalness, double inland, float outline, float erosion, float ridges) {
			float band = EdgeFalloff.band(EdgeFalloff.ruggedness(erosion, ridges), this.band, this.narrowBand);
			return EdgeFalloff.apply(continentalness, inland - EdgeFalloff.inset(outline, this.outlineDepth), band);
		}
	}
}
