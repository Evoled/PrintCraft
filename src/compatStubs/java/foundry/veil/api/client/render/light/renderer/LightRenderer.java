package foundry.veil.api.client.render.light.renderer;

import foundry.veil.api.client.render.light.data.LightData;

/** Compile-time stand-in for Veil (never shipped; the real class comes from Veil at runtime). */
public final class LightRenderer {
    public <T extends LightData> LightRenderHandle<T> addLight(T lightData) {
        throw new UnsupportedOperationException("stub");
    }
}
