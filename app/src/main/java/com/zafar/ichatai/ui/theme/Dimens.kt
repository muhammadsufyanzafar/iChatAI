package com.zafar.ichatai.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/** 4-dp spacing grid. Use these instead of ad-hoc values. */
object Spacing {
    val xxs = 2.dp
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
    val xxxl = 48.dp

    /** Horizontal page padding for content columns. */
    val page = 16.dp

    /** Max readable width for chat content on tablets / foldables. */
    val contentMaxWidth = 760.dp
}

/** Corner radii: restrained, consistent rounding. */
object Radius {
    val xs = 6.dp
    val sm = 10.dp
    val md = 14.dp
    val lg = 20.dp
    val xl = 26.dp
    val pill = 100.dp
}

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(Radius.xs),
    small = RoundedCornerShape(Radius.sm),
    medium = RoundedCornerShape(Radius.md),
    large = RoundedCornerShape(Radius.lg),
    extraLarge = RoundedCornerShape(Radius.xl)
)

/** Motion tokens (M3 duration ladder + easing). One source of truth for every animation in the app. */
object Motion {
    const val SHORT = 150        // short3: selection, state changes
    const val MEDIUM = 250       // medium1: reveal, expand
    const val LONG = 350         // medium4: screen transitions
    const val EXTRA_LONG = 500   // long2: large surfaces, hero
    /** Delay between items of a staggered list entrance. */
    const val STAGGER = 35

    /** Enter / on-screen movement. */
    val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    /** Exit. */
    val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
    val Standard = CubicBezierEasing(0.2f, 0f, 0f, 1f)
}
