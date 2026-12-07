package foundry.veil.api.client.render.light.data;

/** Compile-time stand-in for Veil (never shipped; the real class comes from Veil at runtime). */
public class PointLightData extends LightData {
    public PointLightData() {
    }

    public PointLightData setPosition(double x, double y, double z) {
        throw new UnsupportedOperationException("stub");
    }

    public PointLightData setRadius(float radius) {
        throw new UnsupportedOperationException("stub");
    }

    @Override
    public PointLightData setColor(float red, float green, float blue) {
        throw new UnsupportedOperationException("stub");
    }

    @Override
    public PointLightData setBrightness(float brightness) {
        throw new UnsupportedOperationException("stub");
    }
}
