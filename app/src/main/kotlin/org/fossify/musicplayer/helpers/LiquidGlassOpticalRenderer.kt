package org.fossify.musicplayer.helpers

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.view.View
import androidx.core.graphics.ColorUtils

enum class GlassTier(val shaderValue: Float, val elevationDp: Float) {
    BASE(0f, 4f),
    ELEVATED(1f, 8f),
    FLOATING(2f, 14f)
}

class GlassDrawSpec {
    var left: Float = 0f
    var top: Float = 0f
    var right: Float = 0f
    var bottom: Float = 0f
    var cornerRadiusPx: Float = 0f
    var backdrop: LiquidGlassBackdrop? = null
    var accentColor: Int = 0
    var isDark: Boolean = false
    var tier: GlassTier = GlassTier.ELEVATED
    var touchX: Float = 0f
    var touchY: Float = 0f
    var touchStrength: Float = 0f
    var velocityX: Float = 0f
    var velocityY: Float = 0f
}

/**
 * Zero-allocation optical Liquid Glass renderer with switchable Obsidian & Frosted Glass modes,
 * three-tier depth hierarchy (BASE / ELEVATED / FLOATING), convex lens bending, prism warp,
 * directional 1px specular rims, micro-grain noise, and touch caustics.
 */
class LiquidGlassOpticalRenderer(context: Context) {
    companion object {
        private const val MIN_RADIUS_PX = 1f
        private const val STROKE_WIDTH_DP = 1.0f
        private const val OBSIDIAN_VEIL_COLOR = 0xFF04060E.toInt()
        private const val FROST_DARK_VEIL_COLOR = 0xFF1E2940.toInt()
        private const val LIGHT_VEIL_COLOR = 0xFFF7F9FD.toInt()
        private const val OBSIDIAN_ALPHA_BASE_DARK = 126
        private const val OBSIDIAN_ALPHA_ELEV_DARK = 166
        private const val OBSIDIAN_ALPHA_FLOAT_DARK = 194
        private const val FROST_ALPHA_BASE_DARK = 74
        private const val FROST_ALPHA_ELEV_DARK = 108
        private const val FROST_ALPHA_FLOAT_DARK = 138
        private const val OBSIDIAN_ALPHA_BASE_LIGHT = 116
        private const val OBSIDIAN_ALPHA_ELEV_LIGHT = 154
        private const val OBSIDIAN_ALPHA_FLOAT_LIGHT = 184
        private const val FROST_ALPHA_BASE_LIGHT = 148
        private const val FROST_ALPHA_ELEV_LIGHT = 188
        private const val FROST_ALPHA_FLOAT_LIGHT = 216
        private const val OBSIDIAN_RIM_HIGH = 228
        private const val FROST_RIM_HIGH = 178
        private const val DARK_RIM_LOW = 36
        private const val LIGHT_RIM_HIGH = 248
        private const val LIGHT_RIM_LOW = 92
        private const val PRISM_CYAN = 0xFF66EAFF.toInt()
        private const val PRISM_MAGENTA = 0xFFFF78E6.toInt()
        private const val PRISM_RIM_ALPHA_OBSIDIAN = 156
        private const val PRISM_RIM_ALPHA_FROST = 88
        private const val FALLBACK_ZOOM_BASE = 1.04f
        private const val FALLBACK_ZOOM_ELEV = 1.08f
        private const val FALLBACK_ZOOM_FLOAT = 1.14f
        private const val INNER_GLOW_ALPHA_FLOAT = 54
        private const val INNER_GLOW_ALPHA_ELEV = 30
        private const val INNER_GLOW_ALPHA_BASE = 18
        private const val INNER_GLOW_HEIGHT_RATIO = 0.42f
        private const val CAUSTIC_RADIUS_SCALE = 0.65f
        private const val CAUSTIC_ALPHA_DARK = 108
        private const val CAUSTIC_ALPHA_LIGHT = 128
        private const val FULL_ALPHA = 255
        private const val TINT_STRENGTH_OBSIDIAN = 0.14f
        private const val TINT_STRENGTH_FROST = 0.24f
        private const val TINT_STRENGTH_LIGHT = 0.12f
        private const val HALF = 0.5f
        private const val MIN_TOUCH_STRENGTH = 0.01f
        private const val PAD_AA_PX = 2f
        private const val GRAIN_TILE_SIZE = 64
        private const val GRAIN_ALPHA_MAX = 14
        private const val GRAIN_SEED = 42L
        private const val WHITE_CHANNEL = 255

        private val AGSL_SOURCE = """
            uniform shader uBackdrop;
            uniform float2 uWindowOffset;
            uniform float2 uWindowSize;
            uniform float2 uBackdropSize;
            uniform float2 uCenter;
            uniform float2 uHalfSize;
            uniform float uRadius;
            uniform float2 uTouch;
            uniform float uTouchStrength;
            uniform float2 uVelocity;
            uniform float uIsDark;
            uniform float uGlassStyle;
            uniform float uTier;
            uniform float4 uTint;

            half4 main(float2 fragCoord) {
                float2 p = fragCoord - uCenter;
                float r = min(uRadius, min(uHalfSize.x, uHalfSize.y));
                float2 b = max(uHalfSize - r, float2(0.0));
                float2 q = abs(p) - b;
                float dist = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
                float mask = 1.0 - smoothstep(-1.0, 0.9, dist);
                if (mask <= 0.001) {
                    return half4(0.0);
                }

                float2 sgn = float2(p.x >= 0.0 ? 1.0 : -1.0, p.y >= 0.0 ? 1.0 : -1.0);
                float2 normal = (q.x > 0.0 || q.y > 0.0)
                    ? normalize(max(q, 0.0001)) * sgn
                    : (q.x > q.y ? float2(sgn.x, 0.0) : float2(0.0, sgn.y));

                float isFrost = step(0.5, uGlassStyle);
                float isElev = step(0.5, uTier);
                float isFloat = step(1.5, uTier);

                float bendScale = mix(0.70, mix(1.0, 1.24, isFloat), isElev);
                float rimBand = clamp(min(uHalfSize.x, uHalfSize.y) * mix(0.56, 0.46, isFrost), 14.0, 40.0);
                float edgeT = clamp(1.0 + dist / rimBand, 0.0, 1.0);
                float curve = 1.0 - sqrt(max(0.0, 1.0 - edgeT * edgeT));
                float fresnel = pow(edgeT, mix(2.5, 2.0, isFloat));

                float2 toTouch = fragCoord - uTouch;
                float touchDist = length(toTouch);
                float touchWave = exp(-touchDist * 0.015) * uTouchStrength;
                float2 ripple = (touchDist > 0.5 ? (toTouch / touchDist) : float2(0.0)) * touchWave * -20.0;

                float2 normP = p / max(uHalfSize, float2(1.0));
                float2 centerBend = normP * mix(-14.0, -7.0, isFrost) * bendScale;
                float bendPower = mix(46.0, 30.0, isFrost) * bendScale;
                float2 refractPx = normal * (curve * bendPower) + centerBend + ripple;
                float2 winPos = fragCoord + uWindowOffset;

                float prismAmt = mix(10.5, 5.8, isFrost) * mix(0.65, mix(1.0, 1.22, isFloat), isElev)
                    * (0.28 + edgeT * 0.72);
                float2 dispPx = normal * prismAmt + normP * mix(2.4, 1.1, isFrost);
                float2 invWin = 1.0 / max(uWindowSize, float2(1.0));

                float2 uvR = clamp((winPos + refractPx + dispPx) * invWin, 0.004, 0.996);
                float2 uvY = clamp((winPos + refractPx + dispPx * 0.45) * invWin, 0.004, 0.996);
                float2 uvG = clamp((winPos + refractPx) * invWin, 0.004, 0.996);
                float2 uvC = clamp((winPos + refractPx - dispPx * 0.45) * invWin, 0.004, 0.996);
                float2 uvB = clamp((winPos + refractPx - dispPx) * invWin, 0.004, 0.996);

                half3 sR = uBackdrop.eval(uvR * uBackdropSize).rgb;
                half3 sY = uBackdrop.eval(uvY * uBackdropSize).rgb;
                half3 sG = uBackdrop.eval(uvG * uBackdropSize).rgb;
                half3 sC = uBackdrop.eval(uvC * uBackdropSize).rgb;
                half3 sB = uBackdrop.eval(uvB * uBackdropSize).rgb;

                half3 bg;
                bg.r = sR.r * 0.68h + sY.r * 0.32h;
                bg.g = sG.g * 0.56h + sY.g * 0.22h + sC.g * 0.22h;
                bg.b = sB.b * 0.68h + sC.b * 0.32h;

                // Tiered backdrop saturation: BASE=160%, ELEVATED=180%, FLOATING=200%
                half satBoost = half(mix(1.60, mix(1.80, 2.00, isFloat), isElev));
                half luma = dot(bg, half3(0.299h, 0.587h, 0.114h));
                bg = clamp(mix(half3(luma), bg, satBoost), 0.0h, 1.0h);

                half3 obsidianDark = half3(0.010, 0.014, 0.028);
                half3 frostDark = half3(0.145, 0.185, 0.275);
                half3 darkVeil = mix(obsidianDark, frostDark, half(isFrost));
                half3 lightVeil = mix(half3(0.90, 0.92, 0.96), half3(0.985, 0.990, 1.0), half(isFrost));
                half3 veilColor = uIsDark > 0.5 ? darkVeil : lightVeil;
                half baseDarkAlpha = mix(0.42h, 0.24h, half(isFrost));
                half elevDarkAlpha = mix(0.54h, 0.34h, half(isFrost));
                half floatDarkAlpha = mix(0.64h, 0.44h, half(isFrost));
                half baseLightAlpha = mix(0.22h, 0.40h, half(isFrost));
                half elevLightAlpha = mix(0.32h, 0.52h, half(isFrost));
                half floatLightAlpha = mix(0.42h, 0.64h, half(isFrost));
                half veilAlpha = uIsDark > 0.5
                    ? mix(baseDarkAlpha, mix(elevDarkAlpha, floatDarkAlpha, half(isFloat)), half(isElev))
                    : mix(baseLightAlpha, mix(elevLightAlpha, floatLightAlpha, half(isFloat)), half(isElev));
                half3 tinted = mix(bg, mix(veilColor, half3(uTint.rgb), half(uTint.a)), veilAlpha);

                float2 lightDir = normalize(float2(-0.62, -0.78) + clamp(uVelocity * 0.0006, float2(-0.35), float2(0.35)));
                float directSpec = max(0.0, dot(normal, lightDir));
                float bounceSpec = max(0.0, dot(normal, -lightDir));
                float rimWeight = mix(0.68, mix(1.0, 1.25, isFloat), isElev);
                float rimLight = fresnel * (0.12 + directSpec * 0.92 + bounceSpec * bounceSpec * 0.28) * rimWeight;
                float edgeLine = smoothstep(-1.40, -0.10, dist) * (0.18 + directSpec * 0.82);
                float innerLip = smoothstep(-3.4, -1.2, dist) * (1.0 - smoothstep(-1.2, -0.2, dist))
                    * directSpec * mix(0.10, mix(0.18, 0.26, isFloat), isElev);
                float innerGlint = smoothstep(-16.0, -1.0, dist) * max(0.0, -normP.y)
                    * mix(0.04, mix(0.08, 0.14, isFloat), isElev);
                float sheen = max(0.0, 1.0 - abs((normP.x * 0.65 + normP.y) + 0.6))
                    * mix(0.035, mix(0.065, 0.085, isFloat), isElev);

                float prismHue = clamp(0.5 + 0.5 * (normal.x - normal.y), 0.0, 1.0);
                half3 prismTint = mix(half3(0.30, 0.90, 1.0), half3(1.0, 0.45, 0.88), half(prismHue));
                half prismGain = half(fresnel * edgeLine * mix(0.68, 0.34, isFrost) * rimWeight);

                float grainSeed = dot(fragCoord, float2(12.9898, 78.233));
                float grain = (fract(sin(grainSeed) * 43758.5453) - 0.5) * mix(0.022, 0.032, isFrost);

                half specStrength = half(mix(0.66, 0.48, isFrost));
                half edgeBoost = (uIsDark > 0.5 ? 0.58h : 0.76h) * half(mix(0.75, mix(1.0, 1.18, isFloat), isElev));
                half specular = half(rimLight * specStrength + innerLip + sheen + innerGlint + touchWave * 0.32)
                    + half(edgeLine) * edgeBoost;
                half3 finalRgb = clamp(tinted + half3(specular) + prismTint * prismGain + half3(grain), 0.0h, 1.0h);
                return half4(finalRgb * half(mask), half(mask));
            }
        """.trimIndent()

        private var cachedGrainShader: android.graphics.BitmapShader? = null

        fun getGrainShader(): android.graphics.BitmapShader {
            cachedGrainShader?.let { return it }
            val bmp = android.graphics.Bitmap.createBitmap(
                GRAIN_TILE_SIZE,
                GRAIN_TILE_SIZE,
                android.graphics.Bitmap.Config.ARGB_8888
            )
            val pixels = IntArray(GRAIN_TILE_SIZE * GRAIN_TILE_SIZE)
            val rng = java.util.Random(GRAIN_SEED)
            for (i in pixels.indices) {
                val shade = if (rng.nextBoolean()) WHITE_CHANNEL else 0
                val alpha = rng.nextInt(GRAIN_ALPHA_MAX)
                pixels[i] = Color.argb(alpha, shade, shade, shade)
            }
            bmp.setPixels(pixels, 0, GRAIN_TILE_SIZE, 0, 0, GRAIN_TILE_SIZE, GRAIN_TILE_SIZE)
            return android.graphics.BitmapShader(
                bmp,
                Shader.TileMode.REPEAT,
                Shader.TileMode.REPEAT
            ).also { cachedGrainShader = it }
        }
    }

    private val density = context.resources.displayMetrics.density
    private val glassPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val veilPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val innerGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val grainPaint = Paint().apply { shader = getGrainShader() }
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = STROKE_WIDTH_DP * density
    }
    private val causticPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val backdropMatrix = Matrix()
    private val clipPath = Path()
    private val drawRect = RectF()
    private val windowLoc = IntArray(2)

    private var runtimeShader: RuntimeShader? = createShaderIfSupported()

    private fun createShaderIfSupported(): RuntimeShader? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        return try {
            RuntimeShader(AGSL_SOURCE)
        } catch (ignored: Throwable) {
            null
        }
    }

    fun drawGlassRoundedRect(
        canvas: Canvas,
        hostView: View,
        spec: GlassDrawSpec
    ) {
        val width = spec.right - spec.left
        val height = spec.bottom - spec.top
        if (width <= 1f || height <= 1f) return

        val radius = spec.cornerRadiusPx.coerceIn(MIN_RADIUS_PX, minOf(width, height) * HALF)
        val shader = runtimeShader
        val backdrop = spec.backdrop
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shader != null && backdrop != null) {
            drawWithRuntimeShader(canvas, hostView, shader, backdrop, radius, spec)
            return
        }

        drawFallbackGlass(canvas, hostView, radius, spec)
    }

    private fun drawWithRuntimeShader(
        canvas: Canvas,
        hostView: View,
        shader: RuntimeShader,
        backdrop: LiquidGlassBackdrop,
        radius: Float,
        spec: GlassDrawSpec
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return

        hostView.getLocationInWindow(windowLoc)
        val rootView = hostView.rootView
        val winW = rootView.width.toFloat().coerceAtLeast(1f)
        val winH = rootView.height.toFloat().coerceAtLeast(1f)
        val centerX = (spec.left + spec.right) * HALF
        val centerY = (spec.top + spec.bottom) * HALF
        val halfW = (spec.right - spec.left) * HALF
        val halfH = (spec.bottom - spec.top) * HALF
        val isObsidian = LiquidGlassHelper.isObsidian()
        val tintStrength = when {
            !spec.isDark -> TINT_STRENGTH_LIGHT
            isObsidian -> TINT_STRENGTH_OBSIDIAN
            else -> TINT_STRENGTH_FROST
        }

        shader.setInputShader("uBackdrop", backdrop.shader)
        shader.setFloatUniform("uWindowOffset", windowLoc[0].toFloat(), windowLoc[1].toFloat())
        shader.setFloatUniform("uWindowSize", winW, winH)
        shader.setFloatUniform("uBackdropSize", backdrop.bitmapWidth, backdrop.bitmapHeight)
        shader.setFloatUniform("uCenter", centerX, centerY)
        shader.setFloatUniform("uHalfSize", halfW, halfH)
        shader.setFloatUniform("uRadius", radius)
        shader.setFloatUniform("uTouch", spec.touchX, spec.touchY)
        shader.setFloatUniform("uTouchStrength", spec.touchStrength.coerceIn(0f, 1f))
        shader.setFloatUniform("uVelocity", spec.velocityX, spec.velocityY)
        shader.setFloatUniform("uIsDark", if (spec.isDark) 1f else 0f)
        shader.setFloatUniform("uGlassStyle", if (isObsidian) 0f else 1f)
        shader.setFloatUniform("uTier", spec.tier.shaderValue)
        shader.setFloatUniform(
            "uTint",
            Color.red(spec.accentColor) / FULL_ALPHA.toFloat(),
            Color.green(spec.accentColor) / FULL_ALPHA.toFloat(),
            Color.blue(spec.accentColor) / FULL_ALPHA.toFloat(),
            tintStrength
        )

        glassPaint.shader = shader
        drawRect.set(
            centerX - halfW - PAD_AA_PX,
            centerY - halfH - PAD_AA_PX,
            centerX + halfW + PAD_AA_PX,
            centerY + halfH + PAD_AA_PX
        )
        canvas.drawRect(drawRect, glassPaint)
        glassPaint.shader = null
    }

    private fun drawFallbackGlass(
        canvas: Canvas,
        hostView: View,
        radius: Float,
        spec: GlassDrawSpec
    ) {
        val isObsidian = LiquidGlassHelper.isObsidian()
        drawRect.set(spec.left, spec.top, spec.right, spec.bottom)
        clipPath.rewind()
        clipPath.addRoundRect(drawRect, radius, radius, Path.Direction.CW)

        val saveCount = canvas.save()
        canvas.clipPath(clipPath)

        val backdrop = spec.backdrop
        if (backdrop != null) {
            hostView.getLocationInWindow(windowLoc)
            val rootView = hostView.rootView
            val winW = rootView.width.toFloat().coerceAtLeast(1f)
            val winH = rootView.height.toFloat().coerceAtLeast(1f)
            val zoom = when (spec.tier) {
                GlassTier.BASE -> FALLBACK_ZOOM_BASE
                GlassTier.ELEVATED -> FALLBACK_ZOOM_ELEV
                GlassTier.FLOATING -> FALLBACK_ZOOM_FLOAT
            }
            backdropMatrix.reset()
            backdropMatrix.setScale((winW / backdrop.bitmapWidth) * zoom, (winH / backdrop.bitmapHeight) * zoom)
            backdropMatrix.postTranslate(-windowLoc[0].toFloat(), -windowLoc[1].toFloat())
            backdrop.shader.setLocalMatrix(backdropMatrix)
            glassPaint.shader = backdrop.shader
            canvas.drawRect(drawRect, glassPaint)
            glassPaint.shader = null
        }

        veilPaint.color = resolveFallbackVeilColor(spec, isObsidian)
        canvas.drawRect(drawRect, veilPaint)

        val innerAlpha = when (spec.tier) {
            GlassTier.BASE -> INNER_GLOW_ALPHA_BASE
            GlassTier.ELEVATED -> INNER_GLOW_ALPHA_ELEV
            GlassTier.FLOATING -> INNER_GLOW_ALPHA_FLOAT
        }
        innerGlowPaint.shader = LinearGradient(
            spec.left,
            spec.top,
            spec.left,
            spec.top + drawRect.height() * INNER_GLOW_HEIGHT_RATIO,
            ColorUtils.setAlphaComponent(Color.WHITE, innerAlpha),
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(drawRect, innerGlowPaint)
        innerGlowPaint.shader = null

        canvas.drawRect(drawRect, grainPaint)

        if (spec.touchStrength > MIN_TOUCH_STRENGTH) {
            val causticRadius = maxOf(drawRect.width(), drawRect.height()) * CAUSTIC_RADIUS_SCALE
            val alpha = ((if (spec.isDark) CAUSTIC_ALPHA_DARK else CAUSTIC_ALPHA_LIGHT) * spec.touchStrength).toInt()
                .coerceIn(0, FULL_ALPHA)
            causticPaint.shader = RadialGradient(
                spec.touchX,
                spec.touchY,
                causticRadius,
                ColorUtils.setAlphaComponent(Color.WHITE, alpha),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(drawRect, causticPaint)
            causticPaint.shader = null
        }

        canvas.restoreToCount(saveCount)
        drawFallbackPrismRim(canvas, radius, spec, isObsidian)
    }

    private fun resolveFallbackVeilColor(spec: GlassDrawSpec, isObsidian: Boolean): Int {
        val veilBase = when {
            spec.isDark && isObsidian -> OBSIDIAN_VEIL_COLOR
            spec.isDark -> FROST_DARK_VEIL_COLOR
            else -> LIGHT_VEIL_COLOR
        }
        val tintRatio = when {
            !spec.isDark -> TINT_STRENGTH_LIGHT
            isObsidian -> TINT_STRENGTH_OBSIDIAN
            else -> TINT_STRENGTH_FROST
        }
        val veilAlpha = resolveFallbackVeilAlpha(spec.tier, spec.isDark, isObsidian)
        return ColorUtils.setAlphaComponent(ColorUtils.blendARGB(veilBase, spec.accentColor, tintRatio), veilAlpha)
    }

    private fun resolveFallbackVeilAlpha(tier: GlassTier, isDark: Boolean, isObsidian: Boolean): Int {
        val table = when {
            isDark && isObsidian ->
                intArrayOf(OBSIDIAN_ALPHA_BASE_DARK, OBSIDIAN_ALPHA_ELEV_DARK, OBSIDIAN_ALPHA_FLOAT_DARK)
            isDark ->
                intArrayOf(FROST_ALPHA_BASE_DARK, FROST_ALPHA_ELEV_DARK, FROST_ALPHA_FLOAT_DARK)
            isObsidian ->
                intArrayOf(OBSIDIAN_ALPHA_BASE_LIGHT, OBSIDIAN_ALPHA_ELEV_LIGHT, OBSIDIAN_ALPHA_FLOAT_LIGHT)
            else ->
                intArrayOf(FROST_ALPHA_BASE_LIGHT, FROST_ALPHA_ELEV_LIGHT, FROST_ALPHA_FLOAT_LIGHT)
        }
        return table[tier.ordinal]
    }

    private fun drawFallbackPrismRim(
        canvas: Canvas,
        radius: Float,
        spec: GlassDrawSpec,
        isObsidian: Boolean
    ) {
        val rimHighAlpha = when {
            !spec.isDark -> LIGHT_RIM_HIGH
            isObsidian -> OBSIDIAN_RIM_HIGH
            else -> FROST_RIM_HIGH
        }
        val prismAlpha = if (isObsidian) PRISM_RIM_ALPHA_OBSIDIAN else PRISM_RIM_ALPHA_FROST
        val rimHigh = ColorUtils.setAlphaComponent(Color.WHITE, rimHighAlpha)
        val rimCyan = ColorUtils.setAlphaComponent(PRISM_CYAN, prismAlpha)
        val rimLow = ColorUtils.setAlphaComponent(Color.WHITE, if (spec.isDark) DARK_RIM_LOW else LIGHT_RIM_LOW)
        val rimMagenta = ColorUtils.setAlphaComponent(PRISM_MAGENTA, prismAlpha)
        rimPaint.shader = LinearGradient(
            spec.left,
            spec.top,
            spec.right,
            spec.bottom,
            intArrayOf(rimHigh, rimCyan, rimLow, rimMagenta),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(drawRect, radius, radius, rimPaint)
        rimPaint.shader = null
    }
}
