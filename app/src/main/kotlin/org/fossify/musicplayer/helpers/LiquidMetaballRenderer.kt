package org.fossify.musicplayer.helpers

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.view.View
import androidx.core.graphics.ColorUtils

data class DropletBounds(
    var centerX: Float = 0f,
    var centerY: Float = 0f,
    var halfW: Float = 0f,
    var halfH: Float = 0f,
    var radius: Float = 0f
)

class MetaballDrawSpec(
    val droplets: Array<DropletBounds>
) {
    var count: Int = 0
    var mergeStrength: Float = 0f
    var backdrop: LiquidGlassBackdrop? = null
    var accentColor: Int = 0
    var isDark: Boolean = false
    var touchX: Float = 0f
    var touchY: Float = 0f
    var touchStrength: Float = 0f
}

/**
 * Renders an interconnected cluster of viscous Liquid Glass droplets that fuse with
 * smooth-minimum (smin) metaball refraction bridges when pulled toward each other.
 */
class LiquidMetaballRenderer(context: Context) {
    companion object {
        private const val HALF = 0.5f
        private const val MIN_MERGE_STRENGTH = 0.04f
        private const val MAX_MERGE_K_DP = 18f
        private const val BASE_MERGE_K_DP = 3f
        private const val BRIDGE_NECK_RATIO = 0.36f
        private const val BRIDGE_HALF_ALPHA_DARK = 148
        private const val BRIDGE_HALF_ALPHA_LIGHT = 182
        private const val BRIDGE_RIM_ALPHA_DARK = 115
        private const val BRIDGE_RIM_ALPHA_LIGHT = 205
        private const val STROKE_WIDTH_DP = 1.15f
        private const val DARK_VEIL_COLOR = 0xFF0E121B.toInt()
        private const val LIGHT_VEIL_COLOR = 0xFFF7F9FC.toInt()
        private const val TINT_DARK = 0.24f
        private const val TINT_LIGHT = 0.16f
        private const val PAD_DP = 24f
        private const val FULL_ALPHA = 255f

        private val METABALL_AGSL = """
            uniform shader uBackdrop;
            uniform float2 uWindowOffset;
            uniform float2 uWindowSize;
            uniform float2 uBackdropSize;
            uniform float4 uDrop0;
            uniform float4 uDrop1;
            uniform float4 uDrop2;
            uniform float3 uRadii;
            uniform float uCount;
            uniform float uMergeK;
            uniform float2 uTouch;
            uniform float uTouchStrength;
            uniform float uIsDark;
            uniform float uGlassStyle;
            uniform float4 uTint;

            float sdBox(float2 p, float2 b, float r) {
                float rr = min(r, min(b.x, b.y));
                float2 d = abs(p) - max(b - rr, float2(0.0));
                return length(max(d, 0.0)) + min(max(d.x, d.y), 0.0) - rr;
            }

            float smin(float a, float b, float k) {
                float kk = max(k, 0.001);
                float h = max(kk - abs(a - b), 0.0) / kk;
                return min(a, b) - h * h * kk * 0.25;
            }

            float sceneSdf(float2 pos) {
                float d = sdBox(pos - uDrop0.xy, uDrop0.zw, uRadii.x);
                if (uCount > 1.5) {
                    float d1 = sdBox(pos - uDrop1.xy, uDrop1.zw, uRadii.y);
                    d = smin(d, d1, uMergeK);
                }
                if (uCount > 2.5) {
                    float d2 = sdBox(pos - uDrop2.xy, uDrop2.zw, uRadii.z);
                    d = smin(d, d2, uMergeK);
                }
                return d;
            }

            half4 main(float2 fragCoord) {
                float dist = sceneSdf(fragCoord);
                float mask = 1.0 - smoothstep(-1.0, 0.9, dist);
                if (mask <= 0.001) {
                    return half4(0.0);
                }

                float eps = 1.5;
                float gx = sceneSdf(fragCoord + float2(eps, 0.0)) - sceneSdf(fragCoord - float2(eps, 0.0));
                float gy = sceneSdf(fragCoord + float2(0.0, eps)) - sceneSdf(fragCoord - float2(0.0, eps));
                float2 normal = length(float2(gx, gy)) > 0.0001
                    ? normalize(float2(gx, gy))
                    : float2(0.0, -1.0);

                float isFrost = step(0.5, uGlassStyle);
                float edgeT = clamp(1.0 + dist / mix(26.0, 20.0, isFrost), 0.0, 1.0);
                float curve = 1.0 - sqrt(max(0.0, 1.0 - edgeT * edgeT));
                float fresnel = pow(edgeT, 2.2);

                float2 toTouch = fragCoord - uTouch;
                float touchDist = length(toTouch);
                float touchWave = exp(-touchDist * 0.015) * uTouchStrength;
                float2 ripple = (touchDist > 0.5 ? (toTouch / touchDist) : float2(0.0)) * touchWave * -18.0;

                float2 refractPx = normal * (curve * mix(44.0, 28.0, isFrost)) + ripple;
                float2 winPos = fragCoord + uWindowOffset;
                float2 dispPx = normal * (edgeT * mix(9.6, 4.8, isFrost));

                float2 uvR = clamp((winPos + refractPx + dispPx) / max(uWindowSize, float2(1.0)), 0.004, 0.996);
                float2 uvG = clamp((winPos + refractPx) / max(uWindowSize, float2(1.0)), 0.004, 0.996);
                float2 uvB = clamp((winPos + refractPx - dispPx) / max(uWindowSize, float2(1.0)), 0.004, 0.996);

                half3 bg;
                bg.r = uBackdrop.eval(uvR * uBackdropSize).r;
                bg.g = uBackdrop.eval(uvG * uBackdropSize).g;
                bg.b = uBackdrop.eval(uvB * uBackdropSize).b;
                half luma = dot(bg, half3(0.299h, 0.587h, 0.114h));
                bg = clamp(mix(half3(luma), bg, 1.78h), 0.0h, 1.0h);

                half3 obsidianDark = half3(0.022, 0.032, 0.058);
                half3 frostDark = half3(0.185, 0.225, 0.320);
                half3 veilColor = uIsDark > 0.5
                    ? mix(obsidianDark, frostDark, half(isFrost))
                    : mix(half3(0.90, 0.92, 0.96), half3(0.985, 0.990, 1.0), half(isFrost));
                half veilAlpha = uIsDark > 0.5
                    ? mix(0.54h, 0.34h, half(isFrost))
                    : mix(0.30h, 0.52h, half(isFrost));
                half3 tinted = mix(bg, mix(veilColor, half3(uTint.rgb), half(uTint.a)), veilAlpha);

                float2 lightDir = normalize(float2(-0.62, -0.78));
                float directSpec = max(0.0, dot(normal, lightDir));
                float bounceSpec = max(0.0, dot(normal, -lightDir));
                float rimLight = fresnel * (0.14 + directSpec * 0.88 + bounceSpec * bounceSpec * 0.28);
                float edgeLine = smoothstep(-1.5, -0.15, dist) * (0.22 + directSpec * 0.78);

                float prismHue = clamp(0.5 + 0.5 * (normal.x - normal.y), 0.0, 1.0);
                half3 prismTint = mix(half3(0.30, 0.90, 1.0), half3(1.0, 0.45, 0.88), half(prismHue));
                half prismGain = half(fresnel * edgeLine * mix(0.66, 0.32, isFrost));

                float grain = (fract(sin(dot(fragCoord, float2(12.9898, 78.233))) * 43758.5453) - 0.5) * 0.024;
                half specular = half(rimLight * mix(0.66, 0.46, isFrost) + edgeLine * (uIsDark > 0.5 ? 0.58 : 0.74) + touchWave * 0.30);
                half3 finalRgb = clamp(tinted + half3(specular) + prismTint * prismGain + half3(grain), 0.0h, 1.0h);
                return half4(finalRgb * half(mask), half(mask));
            }
        """.trimIndent()
    }

    private val density = context.resources.displayMetrics.density
    private val fallbackRenderer = LiquidGlassOpticalRenderer(context)
    private val fallbackSpec = GlassDrawSpec()
    private val shaderPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bridgePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bridgeRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = STROKE_WIDTH_DP * density
    }
    private val bridgePath = Path()
    private val boundsRect = RectF()
    private val windowLoc = IntArray(2)
    private var metaballShader: RuntimeShader? = createMetaballShader()

    private fun createMetaballShader(): RuntimeShader? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        return try {
            RuntimeShader(METABALL_AGSL)
        } catch (ignored: Throwable) {
            null
        }
    }

    fun drawDroplets(
        canvas: Canvas,
        hostView: View,
        spec: MetaballDrawSpec
    ) {
        if (spec.count <= 0) return

        val shader = metaballShader
        val backdrop = spec.backdrop
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shader != null && backdrop != null) {
            drawWithMetaballShader(canvas, hostView, shader, backdrop, spec)
            return
        }

        drawFallbackCluster(canvas, hostView, spec)
    }

    private fun drawWithMetaballShader(
        canvas: Canvas,
        hostView: View,
        shader: RuntimeShader,
        backdrop: LiquidGlassBackdrop,
        spec: MetaballDrawSpec
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return

        hostView.getLocationInWindow(windowLoc)
        val root = hostView.rootView
        val winW = root.width.toFloat().coerceAtLeast(1f)
        val winH = root.height.toFloat().coerceAtLeast(1f)

        val d0 = spec.droplets[0]
        val d1 = if (spec.count > 1) spec.droplets[1] else d0
        val d2 = if (spec.count > 2) spec.droplets[2] else d1
        val mergeK = (BASE_MERGE_K_DP + spec.mergeStrength.coerceIn(0f, 1f) * MAX_MERGE_K_DP) * density
        val isObsidian = LiquidGlassHelper.isObsidian()

        shader.setInputShader("uBackdrop", backdrop.shader)
        shader.setFloatUniform("uWindowOffset", windowLoc[0].toFloat(), windowLoc[1].toFloat())
        shader.setFloatUniform("uWindowSize", winW, winH)
        shader.setFloatUniform("uBackdropSize", backdrop.bitmapWidth, backdrop.bitmapHeight)
        shader.setFloatUniform("uDrop0", d0.centerX, d0.centerY, d0.halfW, d0.halfH)
        shader.setFloatUniform("uDrop1", d1.centerX, d1.centerY, d1.halfW, d1.halfH)
        shader.setFloatUniform("uDrop2", d2.centerX, d2.centerY, d2.halfW, d2.halfH)
        shader.setFloatUniform("uRadii", d0.radius, d1.radius, d2.radius)
        shader.setFloatUniform("uCount", spec.count.toFloat())
        shader.setFloatUniform("uMergeK", mergeK)
        shader.setFloatUniform("uTouch", spec.touchX, spec.touchY)
        shader.setFloatUniform("uTouchStrength", spec.touchStrength.coerceIn(0f, 1f))
        shader.setFloatUniform("uIsDark", if (spec.isDark) 1f else 0f)
        shader.setFloatUniform("uGlassStyle", if (isObsidian) 0f else 1f)
        shader.setFloatUniform(
            "uTint",
            Color.red(spec.accentColor) / FULL_ALPHA,
            Color.green(spec.accentColor) / FULL_ALPHA,
            Color.blue(spec.accentColor) / FULL_ALPHA,
            if (spec.isDark) TINT_DARK else TINT_LIGHT
        )

        val pad = PAD_DP * density
        boundsRect.set(-pad, -pad, hostView.width + pad, hostView.height + pad)
        shaderPaint.shader = shader
        canvas.drawRect(boundsRect, shaderPaint)
        shaderPaint.shader = null
    }

    private fun drawFallbackCluster(
        canvas: Canvas,
        hostView: View,
        spec: MetaballDrawSpec
    ) {
        if (spec.mergeStrength > MIN_MERGE_STRENGTH && spec.count > 1) {
            for (i in 0 until spec.count - 1) {
                drawMeniscusBridge(
                    canvas,
                    spec.droplets[i],
                    spec.droplets[i + 1],
                    spec.mergeStrength,
                    spec.accentColor,
                    spec.isDark
                )
            }
        }
        fallbackSpec.backdrop = spec.backdrop
        fallbackSpec.accentColor = spec.accentColor
        fallbackSpec.isDark = spec.isDark
        fallbackSpec.touchX = spec.touchX
        fallbackSpec.touchY = spec.touchY
        fallbackSpec.touchStrength = spec.touchStrength
        fallbackSpec.velocityX = 0f
        fallbackSpec.velocityY = 0f
        for (i in 0 until spec.count) {
            val d = spec.droplets[i]
            fallbackSpec.left = d.centerX - d.halfW
            fallbackSpec.top = d.centerY - d.halfH
            fallbackSpec.right = d.centerX + d.halfW
            fallbackSpec.bottom = d.centerY + d.halfH
            fallbackSpec.cornerRadiusPx = d.radius
            fallbackRenderer.drawGlassRoundedRect(canvas, hostView, fallbackSpec)
        }
    }

    private fun drawMeniscusBridge(
        canvas: Canvas,
        a: DropletBounds,
        b: DropletBounds,
        strength: Float,
        accentColor: Int,
        isDark: Boolean
    ) {
        val midX = (a.centerX + b.centerX) * HALF
        val midY = (a.centerY + b.centerY) * HALF
        val neckHalf = minOf(a.halfH, b.halfH) * (BRIDGE_NECK_RATIO * strength.coerceIn(0f, 1f))
        if (neckHalf <= 1f) return

        val topA = a.centerY - a.halfH * BRIDGE_NECK_RATIO
        val botA = a.centerY + a.halfH * BRIDGE_NECK_RATIO
        val topB = b.centerY - b.halfH * BRIDGE_NECK_RATIO
        val botB = b.centerY + b.halfH * BRIDGE_NECK_RATIO

        bridgePath.rewind()
        bridgePath.moveTo(a.centerX, topA)
        bridgePath.quadTo(midX, midY - neckHalf * HALF, b.centerX, topB)
        bridgePath.lineTo(b.centerX, botB)
        bridgePath.quadTo(midX, midY + neckHalf * HALF, a.centerX, botA)
        bridgePath.close()

        val base = if (isDark) DARK_VEIL_COLOR else LIGHT_VEIL_COLOR
        val tinted = ColorUtils.blendARGB(base, accentColor, if (isDark) TINT_DARK else TINT_LIGHT)
        val fillAlpha = ((if (isDark) BRIDGE_HALF_ALPHA_DARK else BRIDGE_HALF_ALPHA_LIGHT) * strength).toInt()
        bridgePaint.color = ColorUtils.setAlphaComponent(tinted, fillAlpha)
        canvas.drawPath(bridgePath, bridgePaint)

        val rimAlpha = ((if (isDark) BRIDGE_RIM_ALPHA_DARK else BRIDGE_RIM_ALPHA_LIGHT) * strength).toInt()
        bridgeRimPaint.shader = LinearGradient(
            a.centerX,
            midY - neckHalf,
            b.centerX,
            midY + neckHalf,
            ColorUtils.setAlphaComponent(Color.WHITE, rimAlpha),
            ColorUtils.setAlphaComponent(accentColor, rimAlpha),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(bridgePath, bridgeRimPaint)
        bridgeRimPaint.shader = null
    }
}
