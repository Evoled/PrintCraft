package foundry.veil.api.client.render;

import foundry.veil.api.client.render.light.renderer.LightRenderer;

/** Compile-time stand-in for Veil (never shipped; the real class comes from Veil at runtime). */
public class VeilRenderer {
    public LightRenderer getLightRenderer() {
        throw new UnsupportedOperationException("stub");
    }
}
