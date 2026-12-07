package foundry.veil.api.client.render.light.data;

import org.joml.Quaternionf;
import org.joml.Vector3d;

/** Compile-time stand-in for Veil (never shipped; the real class comes from Veil at runtime). */
public class SpotLightData extends LightData {
    public SpotLightData() {
    }

    public Vector3d getPositionMutable() {
        throw new UnsupportedOperationException("stub");
    }

    public Quaternionf getOrientationMutable() {
        throw new UnsupportedOperationException("stub");
    }

    /** Radians. */
    public SpotLightData setAngle(float angle) {
        throw new UnsupportedOperationException("stub");
    }

    public SpotLightData setDistance(float distance) {
        throw new UnsupportedOperationException("stub");
    }

    public SpotLightData setOcclusionEnabled(boolean occlusionEnabled) {
        throw new UnsupportedOperationException("stub");
    }

    @Override
    public SpotLightData setColor(float red, float green, float blue) {
        throw new UnsupportedOperationException("stub");
    }

    @Override
    public SpotLightData setBrightness(float brightness) {
        throw new UnsupportedOperationException("stub");
    }
}
