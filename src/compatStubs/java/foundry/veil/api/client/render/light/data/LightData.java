package foundry.veil.api.client.render.light.data;

/** Compile-time stand-in for Veil (never shipped; the real class comes from Veil at runtime). */
public abstract class LightData {
    public LightData setColor(float red, float green, float blue) {
        throw new UnsupportedOperationException("stub");
    }

    public LightData setBrightness(float brightness) {
        throw new UnsupportedOperationException("stub");
    }
}
