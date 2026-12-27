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

class GlassDrawSpec {
    var left: Float = 0f
    var top: Float = 0f
    var right: Float = 0f
    var bottom: Float = 0f
    var cornerRadiusPx: Float = 0f
    var backdrop: LiquidGlassBackdrop? = null
    var accentColor: Int = 0
    var isDark: Boolean = false
    var touchX: Float = 0f
    var touchY: Float = 0f
    var touchStrength: Float = 0f
    var velocityX: Float = 0f
    var velocityY: Float = 0f
}

/**
 * Zero-allocation optical Liquid Glass renderer.
 * Uses GPU AGSL RuntimeShader on Android 13+ for Snell edge refraction, chromatic dispersion,
 * Fresnel rim lighting, and touch caustics, with a smooth Canvas shader fallback on Android 8-12.
 */
class LiquidGlassOpticalRenderer(context: Context) {
    companion object {
        private const val MIN_RADIUS_PX = 1f
        private const val STROKE_WIDTH_DP = 1.15f
        private const val DARK_VEIL_COLOR = 0xFF0E121B.toInt()
        private const val LIGHT_VEIL_COLOR = 0xFFF7F9FC.toInt()
        private const val DARK_VEIL_ALPHA = 136
        private const val LIGHT_VEIL_ALPHA = 172
        private const val DARK_RIM_HIGH = 155
        private const val DARK_RIM_LOW = 34
        private const val LIGHT_RIM_HIGH = 235
        private const val LIGHT_RIM_LOW = 92
        private const val FALLBACK_ZOOM = 1.08f
        private const val CAUSTIC_RADIUS_SCALE = 0.65f
        private const val CAUSTIC_ALPHA_DARK = 95
        private const val CAUSTIC_ALPHA_LIGHT = 120
        private const val FULL_ALPHA = 255
        private const val TINT_STRENGTH_DARK = 0.22f
        private const val TINT_STRENGTH_LIGHT = 0.14f
        private const val HALF = 0.5f
        private const val MIN_TOUCH_STRENGTH = 0.01f
        private const val PAD_AA_PX = 2f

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

                float rimBand = clamp(min(uHalfSize.x, uHalfSize.y) * 0.55, 14.0, 34.0);
                float rim = smoothstep(-rimBand, 0.0, dist);
                float fresnel = rim * rim;

                float2 toTouch = fragCoord - uTouch;
                float touchDist = length(toTouch);
                float touchWave = exp(-touchDist * 0.018) * uTouchStrength;
                float2 ripple = (touchDist > 0.5 ? (toTouch / touchDist) : float2(0.0)) * touchWave * -14.0;

                float2 centerBend = (p / max(uHalfSize, float2(1.0))) * -6.0;
                float2 refractPx = normal * (fresnel * 26.0) + centerBend + ripple;
                float2 winPos = fragCoord + uWindowOffset;
                float2 dispPx = normal * (rim * 2.8);

                float2 uvR = clamp((winPos + refractPx + dispPx) / max(uWindowSize, float2(1.0)), 0.004, 0.996);
                float2 uvG = clamp((winPos + refractPx) / max(uWindowSize, float2(1.0)), 0.004, 0.996);
                float2 uvB = clamp((winPos + refractPx - dispPx) / max(uWindowSize, float2(1.0)), 0.004, 0.996);

                half3 bg;
                bg.r = uBackdrop.eval(uvR * uBackdropSize).r;
                bg.g = uBackdrop.eval(uvG * uBackdropSize).g;
                bg.b = uBackdrop.eval(uvB * uBackdropSize).b;

                half3 veilColor = uIsDark > 0.5 ? half3(0.055, 0.070, 0.105) : half3(0.965, 0.975, 0.992);
                half veilAlpha = uIsDark > 0.5 ? 0.42h : 0.56h;
                half3 tinted = mix(bg, mix(veilColor, half3(uTint.rgb), half(uTint.a)), veilAlpha);

                float2 lightDir = normalize(float2(-0.55, -0.82) + clamp(uVelocity * 0.0005, float2(-0.35), float2(0.35)));
                float directSpec = max(0.0, dot(normal, lightDir));
                float bounceSpec = max(0.0, dot(normal, -lightDir));
                float rimLight = fresnel * (0.20 + directSpec * 0.68 + bounceSpec * bounceSpec * 0.24);
                float edgeLine = smoothstep(-2.4, -0.3, dist) * (0.26 + directSpec * 0.62);

                half specular = half(rimLight * 0.46 + edgeLine * (uIsDark > 0.5 ? 0.34 : 0.62) + touchWave * 0.26);
                half3 finalRgb = clamp(tinted + half3(specular), 0.0h, 1.0h);
                return half4(finalRgb * half(mask), half(mask));
            }
        """.trimIndent()
    }

    private val density = context.resources.displayMetrics.density
    private val glassPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val veilPaint = Paint(Paint.ANTI_ALIAS_FLAG)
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
        shader.setFloatUniform(
            "uTint",
            backdrop.tintRed(),
            backdrop.tintGreen(),
            backdrop.tintBlue(),
            if (spec.isDark) TINT_STRENGTH_DARK else TINT_STRENGTH_LIGHT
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
            val scaleX = (winW / backdrop.bitmapWidth) * FALLBACK_ZOOM
            val scaleY = (winH / backdrop.bitmapHeight) * FALLBACK_ZOOM
            backdropMatrix.reset()
            backdropMatrix.setScale(scaleX, scaleY)
            backdropMatrix.postTranslate(-windowLoc[0].toFloat(), -windowLoc[1].toFloat())
            backdrop.shader.setLocalMatrix(backdropMatrix)
            glassPaint.shader = backdrop.shader
            canvas.drawRect(drawRect, glassPaint)
            glassPaint.shader = null
        }

        val veilBase = if (spec.isDark) DARK_VEIL_COLOR else LIGHT_VEIL_COLOR
        val tintRatio = if (spec.isDark) TINT_STRENGTH_DARK else TINT_STRENGTH_LIGHT
        val veilColor = ColorUtils.blendARGB(veilBase, spec.accentColor, tintRatio)
        val veilAlpha = if (spec.isDark) DARK_VEIL_ALPHA else LIGHT_VEIL_ALPHA
        veilPaint.color = ColorUtils.setAlphaComponent(veilColor, veilAlpha)
        canvas.drawRect(drawRect, veilPaint)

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

        val rimHigh = ColorUtils.setAlphaComponent(Color.WHITE, if (spec.isDark) DARK_RIM_HIGH else LIGHT_RIM_HIGH)
        val rimLow = ColorUtils.setAlphaComponent(Color.WHITE, if (spec.isDark) DARK_RIM_LOW else LIGHT_RIM_LOW)
        rimPaint.shader = LinearGradient(
            spec.left,
            spec.top,
            spec.right,
            spec.bottom,
            intArrayOf(rimHigh, rimLow, ColorUtils.setAlphaComponent(spec.accentColor, DARK_RIM_LOW)),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(drawRect, radius, radius, rimPaint)
        rimPaint.shader = null
    }
}
