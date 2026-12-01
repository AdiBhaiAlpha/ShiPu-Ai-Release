package com.example.ui.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.BrandAccentLight
import com.example.ui.theme.CmykCyanInk
import com.example.ui.theme.CmykMagentaInk
import com.example.ui.theme.CmykYellowInk
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Animated CMYK-ink morphing ambient backdrop.
 * Uses soft, low-glare CMYK print-ink tones (Cyan, Magenta, Yellow) drifting gently
 * over a deep carbon-ink canvas to give frosted glass layers organic depth without harsh sRGB glare.
 */
@Composable
fun MorphyCmykBackdrop(
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "cmyk_morph_bg")

    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 18000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orbital_phase"
    )

    val breathe by infiniteTransition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "blob_breathe"
    )

    val bgColor = MaterialTheme.colorScheme.background

    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(color = bgColor)

        val w = size.width
        val h = size.height

        // 1. Upper-left CMYK Cyan-Teal ink aurora
        val cyanCenter = Offset(
            x = w * (0.24f + 0.08f * cos(phase)),
            y = h * (0.18f + 0.05f * sin(phase))
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    CmykCyanInk.copy(alpha = 0.24f),
                    CmykCyanInk.copy(alpha = 0.08f),
                    Color.Transparent
                ),
                center = cyanCenter,
                radius = w * 0.72f * breathe
            ),
            radius = w * 0.72f * breathe,
            center = cyanCenter
        )

        // 2. Center-right CMYK Magenta-Plum ink aurora (bleeds softly behind glass card)
        val magentaCenter = Offset(
            x = w * (0.82f + 0.07f * sin(phase * 0.8f)),
            y = h * (0.48f + 0.06f * cos(phase * 0.9f))
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    CmykMagentaInk.copy(alpha = 0.19f),
                    CmykMagentaInk.copy(alpha = 0.06f),
                    Color.Transparent
                ),
                center = magentaCenter,
                radius = w * 0.68f
            ),
            radius = w * 0.68f,
            center = magentaCenter
        )

        // 3. Lower-left CMYK Ochre-Yellow ink glow
        val yellowCenter = Offset(
            x = w * (0.18f + 0.06f * sin(phase + 1.4f)),
            y = h * (0.80f + 0.04f * cos(phase + 0.8f))
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    CmykYellowInk.copy(alpha = 0.13f),
                    CmykYellowInk.copy(alpha = 0.04f),
                    Color.Transparent
                ),
                center = yellowCenter,
                radius = w * 0.60f * (2f - breathe * 0.9f)
            ),
            radius = w * 0.60f * (2f - breathe * 0.9f),
            center = yellowCenter
        )

        // 4. Subtle organic morphing ribbon wave across upper-mid field
        val wavePath = Path().apply {
            val baseY = h * 0.34f
            moveTo(0f, baseY)
            cubicTo(
                w * 0.30f,
                baseY - h * 0.07f * sin(phase),
                w * 0.68f,
                baseY + h * 0.07f * cos(phase),
                w,
                baseY - h * 0.02f * sin(phase * 1.3f)
            )
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
        drawPath(
            path = wavePath,
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.018f),
                    Color.Transparent
                ),
                startY = h * 0.25f,
                endY = h * 0.72f
            )
        )
    }
}

/**
 * Borderless frosted glass container with whisper-soft edge-lit top specular sheen
 * and zero heavy borders.
 */
@Composable
fun BorderlessGlassSurface(
    modifier: Modifier = Modifier,
    cornerRadiusDp: Float = 28f,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadiusDp.dp)

    Box(
        modifier = modifier
            .clip(shape)
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.085f),
                        Color.White.copy(alpha = 0.042f),
                        Color.White.copy(alpha = 0.025f)
                    )
                )
            )
            .drawBehind {
                // Whisper-thin top-edge specular sheen only (fades to transparent — feels borderless)
                val r = cornerRadiusDp.dp.toPx()
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.16f),
                            Color.White.copy(alpha = 0.03f),
                            Color.Transparent
                        ),
                        startY = 0f,
                        endY = size.height * 0.42f
                    ),
                    cornerRadius = CornerRadius(r, r),
                    style = Stroke(width = 0.8.dp.toPx())
                )
            },
        content = content
    )
}

/**
 * Borderless, frosted-glass TextField with soft CMYK focus illumination.
 * Zero outer border lines; relies on subtle frosted tonal shift on focus.
 */
@Composable
fun BorderlessGlassTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    leadingIcon: ImageVector,
    modifier: Modifier = Modifier,
    trailingIcon: (@Composable () -> Unit)? = null,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    val containerColor by animateColorAsState(
        targetValue = if (isFocused) {
            CmykCyanInk.copy(alpha = 0.15f)
        } else {
            Color.White.copy(alpha = 0.055f)
        },
        animationSpec = tween(durationMillis = 220),
        label = "glass_field_bg"
    )

    val iconTint by animateColorAsState(
        targetValue = if (isFocused) {
            BrandAccentLight
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
        },
        animationSpec = tween(durationMillis = 220),
        label = "glass_field_icon"
    )

    val shape = RoundedCornerShape(18.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        containerColor,
                        if (isFocused) Color.White.copy(alpha = 0.085f) else Color.White.copy(alpha = 0.04f)
                    )
                )
            )
            .drawBehind {
                if (isFocused) {
                    val r = 18.dp.toPx()
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                BrandAccentLight.copy(alpha = 0.24f),
                                Color.Transparent
                            )
                        ),
                        cornerRadius = CornerRadius(r, r),
                        style = Stroke(width = 0.8.dp.toPx())
                    )
                }
            }
    ) {
        TextField(
            value = value,
            onValueChange = onValueChange,
            interactionSource = interactionSource,
            label = {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isFocused) BrandAccentLight else MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            placeholder = {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp)
                )
            },
            trailingIcon = trailingIcon,
            visualTransformation = visualTransformation,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 15.sp,
                lineHeight = 22.sp,
                color = MaterialTheme.colorScheme.onSurface
            ),
            shape = shape,
            modifier = Modifier.fillMaxWidth(),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                disabledContainerColor = Color.Transparent,
                errorContainerColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
                errorIndicatorColor = Color.Transparent,
                cursorColor = BrandAccentLight,
                focusedTextColor = MaterialTheme.colorScheme.onSurface,
                unfocusedTextColor = MaterialTheme.colorScheme.onSurface
            )
        )
    }
}
