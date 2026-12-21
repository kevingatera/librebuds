// LibreBuds - Copyright (C) 2026 LibreBuds contributors - SPDX-License-Identifier: GPL-3.0-or-later
package io.github.librebuds.ui.components

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import io.github.librebuds.R
import io.github.librebuds.state.AppPreferences

/** A local choice for the Pro 5 artwork. Model IDs alone do not establish the finish. */
enum class Pro5Finish(@param:StringRes val label: Int, private val rgb: Int) {
    GREY(R.string.finish_grey, 0x48494F),
    WHITE(R.string.finish_white, 0xFFFFFF),
    SAND(R.string.finish_sand, 0xD5BEA6),
    BLUE(R.string.finish_blue, 0x405674);

    fun effect(video: Boolean = false): RenderEffect? {
        if (this == WHITE) return null
        val shader = RuntimeShader(FINISH_SHADER)
        shader.setFloatUniform("finish", (rgb shr 16) / 255f, (rgb shr 8 and 255) / 255f, (rgb and 255) / 255f)
        shader.setFloatUniform("video", if (video) 1f else 0f)
        return RenderEffect.createRuntimeShaderEffect(shader, "image")
    }

    companion object {
        const val PROFILE = "freebuds-pro-5"

        fun forProfile(profileId: String?, finish: Pro5Finish): Pro5Finish =
            if (profileId == PROFILE) finish else WHITE

        fun fromPreference(name: String?): Pro5Finish = entries.firstOrNull { it.name == name } ?: GREY
    }
}

@Composable
fun Modifier.productFinish(profileId: String?, preview: Pro5Finish? = null): Modifier {
    if (profileId != Pro5Finish.PROFILE) return this
    val context = LocalContext.current
    val finish = preview ?: remember(context) { AppPreferences(context).pro5Finish }
    val effect = remember(finish) { finish.effect()?.asComposeRenderEffect() } ?: return this
    return graphicsLayer { renderEffect = effect }
}

// The WebP artwork has alpha. For video, the dark clip's neutral backdrop supplies
// the matte, even in light mode. Keep the indicator light and the metallic highlights.
private const val FINISH_SHADER = """
    uniform shader image;
    uniform float3 finish;
    uniform float video;
    const float3 LUMA = float3(0.2126, 0.7152, 0.0722);
    // How much the pixel at pos looks like the dark clip's backdrop (luminance about 0.105).
    float backdrop(float2 pos) {
        half4 p = image.eval(pos);
        if (p.a < 0.001) return 1.0;
        return 1.0 - smoothstep(0.02, 0.045, abs(dot(p.rgb / p.a, LUMA) - 0.105));
    }
    half4 main(float2 pos) {
        half4 pixel = image.eval(pos);
        if (pixel.a < 0.001) return pixel;
        float3 c = pixel.rgb / pixel.a;
        float y = dot(c, LUMA);
        float led = smoothstep(0.03, 0.14, c.g - max(c.r, c.b));
        float coverage = 1.0;
        if (video > 0.5) {
            // Keep the black vents while removing the grey background and softening its edge.
            float vent = 1.0 - smoothstep(0.04, 0.09, y);
            if (vent > 0.0) {
                // Compression noise just outside the outline dips as dark as a vent and showed as
                // dark specks around the case. A real vent sits inside the case, not next to backdrop.
                const float r = 5.0;
                float around = backdrop(pos + float2(r, 0)) + backdrop(pos - float2(r, 0)) +
                    backdrop(pos + float2(0, r)) + backdrop(pos - float2(0, r)) +
                    backdrop(pos + float2(r, r)) + backdrop(pos - float2(r, r)) +
                    backdrop(pos + float2(r, -r)) + backdrop(pos - float2(r, -r));
                vent *= 1.0 - smoothstep(0.1, 0.35, around / 8.0);
            }
            coverage = max(max(vent, led), smoothstep(0.18, 0.50, y));
        }
        float3 body = finish * pow(y / 0.90, 2.4);
        body = mix(body, float3(1.0), 0.60 * smoothstep(0.94, 1.0, y));
        float alpha = coverage * pixel.a;
        return half4(mix(body, c, led) * alpha, alpha);
    }
"""
