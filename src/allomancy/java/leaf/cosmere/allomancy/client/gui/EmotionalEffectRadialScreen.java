package leaf.cosmere.allomancy.client.gui;

import leaf.cosmere.allomancy.common.manifestation.EmotionalAllomancy;
import leaf.cosmere.allomancy.common.manifestation.EmotionalAllomancyManager;
import leaf.cosmere.allomancy.common.network.packets.EmotionalEffectSelectMessage;
import leaf.cosmere.allomancy.common.registries.AllomancyManifestations;
import leaf.cosmere.api.Metals;
import leaf.cosmere.api.manifestation.Manifestation;
import leaf.cosmere.common.cap.entity.SpiritwebCapability;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import java.util.*;

public class EmotionalEffectRadialScreen extends Screen {
    private final boolean zincActive;
    private final boolean brassActive;
    private final List<MobEffect> effects = new ArrayList<>();

    public EmotionalEffectRadialScreen(boolean zincActive, boolean brassActive) {
        super(Component.literal("Emotional Effects"));
        this.zincActive = zincActive;
        this.brassActive = brassActive;
    }

    @Override
    protected void init() {
        super.init();
        rebuildEffects();
    }

    private void rebuildEffects() {
        effects.clear();
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null) return;
        var opt = SpiritwebCapability.get(player);
        if (opt == null || !opt.isPresent()) return;
        var data = opt.resolve().orElse(null);
        if (data == null) return;

        Manifestation zinc = AllomancyManifestations.ALLOMANCY_POWERS.get(Metals.MetalType.ZINC).get();
        Manifestation brass = AllomancyManifestations.ALLOMANCY_POWERS.get(Metals.MetalType.BRASS).get();
        int range = 8;
        if (zincActive && zinc instanceof leaf.cosmere.allomancy.common.manifestation.AllomancyManifestation am) range = Math.max(range, am.getRange(data));
        if (brassActive && brass instanceof leaf.cosmere.allomancy.common.manifestation.AllomancyManifestation am2) range = Math.max(range, am2.getRange(data));

        int state = 0;
        if (zincActive && zinc != null) state = data.getState(zinc);
        else if (brassActive && brass != null) state = data.getState(brass);

        List<LivingEntity> targets = EmotionalAllomancy.getTargets(player, state, range);
        LinkedHashSet<MobEffect> set = new LinkedHashSet<>();
        for (LivingEntity t : targets) {
            for (MobEffectInstance inst : t.getActiveEffects()) {
                if (inst != null && inst.getEffect() != null) set.add(inst.getEffect());
            }
        }
        effects.addAll(set);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(g);
        int cx = this.width / 2;
        int cy = this.height / 2;
        g.drawCenteredString(this.font, this.title, cx, cy - 90, 0xFFFFFF);

        if (effects.isEmpty()) {
            g.drawCenteredString(this.font, Component.literal("No effects in range"), cx, cy, 0xAAAAAA);
            super.render(g, mouseX, mouseY, partialTick);
            return;
        }

        int radius = 70;
        int n = effects.size();
        for (int i = 0; i < n; i++) {
            double ang = (-Math.PI / 2.0) + (2 * Math.PI * i / n);
            int x = cx + (int)(Math.cos(ang) * radius) - 9;
            int y = cy + (int)(Math.sin(ang) * radius) - 9;
            MobEffect effect = effects.get(i);
            var sprite = Minecraft.getInstance().getMobEffectTextures().get(effect);
            if (sprite != null) {
                g.blit(x, y, 0, 18, 18, sprite);
            } else {
                g.fill(x, y, x + 18, y + 18, 0x66FFFFFF);
            }

            boolean hovered = mouseX >= x && mouseX <= x+18 && mouseY >= y && mouseY <= y+18;
            if (hovered) {
                List<Component> tip = new ArrayList<>();
                tip.add(Component.translatable(effect.getDescriptionId()));
                if (zincActive && brassActive) {
                    tip.add(Component.literal("LMB: toggle Riot | RMB: toggle Soothe"));
                } else if (zincActive) {
                    tip.add(Component.literal("Click: toggle Riot selection"));
                } else {
                    tip.add(Component.literal("Click: toggle Soothe selection"));
                }
                g.renderTooltip(this.font, tip, Optional.empty(), mouseX, mouseY);
            }
        }
        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int cx = this.width / 2;
        int cy = this.height / 2;
        int radius = 70;
        int n = effects.size();
        for (int i = 0; i < n; i++) {
            double ang = (-Math.PI / 2.0) + (2 * Math.PI * i / n);
            int x = cx + (int)(Math.cos(ang) * radius) - 9;
            int y = cy + (int)(Math.sin(ang) * radius) - 9;
            if (mouseX >= x && mouseX <= x+18 && mouseY >= y && mouseY <= y+18) {
                MobEffect effect = effects.get(i);
                ResourceLocation id = net.minecraft.core.registries.BuiltInRegistries.MOB_EFFECT.getKey(effect);
                if (id == null) return true;
                if (zincActive && brassActive) {
                    if (button == 0) sendToggle(true, id);
                    if (button == 1) sendToggle(false, id);
                } else if (zincActive) {
                    sendToggle(true, id);
                } else if (brassActive) {
                    sendToggle(false, id);
                }
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private void sendToggle(boolean riot, ResourceLocation effectId) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        // local mirror
        MobEffect effect = net.minecraft.core.registries.BuiltInRegistries.MOB_EFFECT.get(effectId);
        if (effect != null) {
            EmotionalAllomancyManager.toggleSelectedEffect(riot, mc.player.getUUID(), effect);
        }
        leaf.cosmere.allomancy.common.Allomancy.packetHandler().sendToServer(new EmotionalEffectSelectMessage(riot, effectId.toString()));
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
