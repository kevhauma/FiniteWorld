package io.github.kevhauma.finiteworld.anchor;

import net.minecraft.util.StringRepresentable;

/**
 * How much of vanilla's ocean stays inside the island, chosen at world creation: {@code keep} is the share of each ocean's
 * depth below the land floor that is kept ({@link #land}).
 */
public enum InlandOceans implements StringRepresentable {
	NORMAL("normal", 1.0F),
	FEWER("fewer", 0.25F),
	NONE("none", 0.0F);

	public static final StringRepresentable.EnumCodec<InlandOceans> CODEC = StringRepresentable.fromEnum(InlandOceans::values);
	// Just above vanilla's coast range (to -0.11), and below every inland box, which the planner cuts to -0.11 plus its margin.
	static final float LAND_FLOOR = -0.10F;
	private final String name;
	private final float keep;

	InlandOceans(String name, float keep) {
		this.name = name;
		this.keep = keep;
	}

	/**
	 * Continentalness lifted toward the land floor, keeping {@code keep} of its depth below it, except where an anchor disc
	 * reaches ({@code reach} 1 at its centre, 0 outside): an anchor's centre keeps the climate its offset was planned from,
	 * so beaches and mushroom fields, anchored below the floor, are still found. Continentalness above the floor is unchanged.
	 */
	public float land(float continentalness, float reach) {
		return continentalness < LAND_FLOOR ? continentalness + (1.0F - reach) * (1.0F - this.keep) * (LAND_FLOOR - continentalness) : continentalness;
	}

	@Override
	public String getSerializedName() {
		return this.name;
	}
}
