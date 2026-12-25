package com.abyssredemption.absmod.client;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import net.minecraft.client.renderer.MultiBufferSource;

/** Camera-relative geometry must be submitted in the same AFTER_PARTICLES callback. */
public final class EffectBuffers {
    private EffectBuffers() {}

    public static MultiBufferSource.BufferSource immediate(MultiBufferSource.BufferSource level) {
        // The vanilla source flushes one named layer. Iris batches the entire level and
        // ignores endBatch(type), so a late draw cannot rely on a subsequent entity pass.
        // Keep the fallback private: flushing the world's other layers breaks their order.
        return level.getClass() == MultiBufferSource.BufferSource.class ? level : Local.SOURCE;
    }

    private static final class Local {
        // One render-thread scratch buffer, lazily reused across effects and resource reloads.
        private static final MultiBufferSource.BufferSource SOURCE =
                MultiBufferSource.immediate(new ByteBufferBuilder(65536));
    }
}
