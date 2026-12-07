package foundry.veil.api.client.render;

/** Compile-time stand-in for Veil (never shipped; the real class comes from Veil at runtime). */
public final class VeilRenderSystem {
    private VeilRenderSystem() {
    }

    public static VeilRenderer renderer() {
        throw new UnsupportedOperationException("stub");
    }
}
