/*
 * File updated ~ 4 - 11 - 2023 ~ Leaf
 */

package leaf.cosmere.allomancy.common.config;

import leaf.cosmere.common.config.ICosmereConfig;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.config.ModConfig.Type;

public class AllomancyClientConfig implements ICosmereConfig
{
	private final ForgeConfigSpec configSpec;
	public final ForgeConfigSpec.BooleanValue drawMetalLines;
	public final ForgeConfigSpec.BooleanValue drawMetalBoxes;
	public final ForgeConfigSpec.BooleanValue canHearRain;
	public final ForgeConfigSpec.IntValue pixelationAmount;
	public final ForgeConfigSpec.BooleanValue alternateHud;
	public final ForgeConfigSpec.IntValue extrasXOffset;
	public final ForgeConfigSpec.IntValue extrasYOffset;
	public final ForgeConfigSpec.IntValue backgroundColor;
	public final ForgeConfigSpec.IntValue barColor;

	AllomancyClientConfig()
	{
		ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
		builder.comment("Client Config. This config only exists on the client").push("Allomancy");

		drawMetalLines = builder.comment("Iron/Steel vision draws metal lines between the user and the source of metal").define("drawMetalLines", true);
		drawMetalBoxes = builder.comment("Iron/Steel vision draws a blue box overlay over blocks that contain metal").define("drawMetalBoxes", true);
		canHearRain = builder.comment("Allomantic Tin picks up rain sounds, generating a sculk particle to player and showing an image at position of sound").define("canHearRain", true);
		pixelationAmount = builder.comment("Amount of pixelation on the Allomancy power wheel").defineInRange("pixelationAmount", 1, 1, 10);
		alternateHud = builder.comment("Enable the integrated alternate Allomancy HUD (burning metals/speedometer). ON by default.").define("alternateHud", true);
		extrasXOffset = builder.comment("Extras HUD X offset").defineInRange("extras_x_offset", 0, -2000, 2000);
		extrasYOffset = builder.comment("Extras HUD Y offset").defineInRange("extras_y_offset", 0, -2000, 2000);
		backgroundColor = builder.comment("HUD background color (ARGB int)").defineInRange("background_color", 0xAA1A1410, Integer.MIN_VALUE, Integer.MAX_VALUE);
		barColor = builder.comment("HUD bar color (ARGB int)").defineInRange("bar_color", 0xFFD6A84A, Integer.MIN_VALUE, Integer.MAX_VALUE);

		builder.pop();
		configSpec = builder.build();
	}

	@Override
	public String getFileName()
	{
		return "AllomancyClient";
	}

	@Override
	public ForgeConfigSpec getConfigSpec()
	{
		return configSpec;
	}

	@Override
	public Type getConfigType()
	{
		return Type.CLIENT;
	}

	@Override
	public void clearCache()
	{
		drawMetalBoxes.clearCache();
		drawMetalLines.clearCache();
		canHearRain.clearCache();
	}
}