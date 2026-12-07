package foundry.veil.api.client.render.light.renderer;

import foundry.veil.api.client.render.light.data.LightData;
import org.lwjgl.system.NativeResource;

/** Compile-time stand-in for Veil (never shipped; the real interface comes from Veil at runtime). */
public interface LightRenderHandle<T extends LightData> extends NativeResource {
    T getLightData();

    void markDirty();

    boolean isValid();
}
