package com.zafar.ichatai.ui.theme

import androidx.compose.ui.graphics.Color

/*
 * iChatAI colour tokens.
 *
 * Neutral, low-chroma surfaces let content (and the user's accent colour) lead. Contrast pairs are chosen
 * for WCAG AA on body text: onBackground/onSurface ≥ 13:1, secondary text ≥ 5.5:1 in both themes.
 * Names are kept from the previous palette so existing screens keep compiling; values are new.
 */

// ---- Dark
val DarkBaseBackground = Color(0xFF0E0E11)
val DarkCardContainer = Color(0xFF17171B)        // surface / surfaceContainer
val DarkElevatedSurface = Color(0xFF212127)      // surfaceVariant / surfaceContainerHigh
val DarkHighestSurface = Color(0xFF2A2A31)
val DarkPrimaryText = Color(0xFFF4F4F5)
val DarkSecondaryText = Color(0xFFA6A6B0)
val DarkDisabledText = Color(0xFF6B6B76)
val DarkPrimaryAccent = Color(0xFFA78BFA)        // violet 400: readable on dark surfaces
val DarkSecondaryAccent = Color(0xFF7DD3FC)
val DarkSuccess = Color(0xFF34D399)
val DarkError = Color(0xFFF87171)
val DarkBorder = Color(0xFF2E2E36)
val DarkOutlineVariant = Color(0xFF24242B)
val DarkGray = Color(0xFF3F3F46)

// ---- Light
val LightBaseBackground = Color(0xFFFAFAFB)
val LightCardContainer = Color(0xFFFFFFFF)
val LightElevatedSurface = Color(0xFFF1F1F4)
val LightHighestSurface = Color(0xFFE9E9EE)
val LightPrimaryText = Color(0xFF17171C)
val LightSecondaryText = Color(0xFF5A5A66)
val LightDisabledText = Color(0xFF9A9AA6)
val LightPrimaryAccent = Color(0xFF6D4AE8)       // iChatAI violet
val LightSecondaryAccent = Color(0xFF0B7BB8)
val LightSuccess = Color(0xFF0F8A5F)
val LightError = Color(0xFFD12F2F)
val LightBorder = Color(0xFFE3E3EA)
val LightOutlineVariant = Color(0xFFEDEDF2)
val LightGray = Color(0xFFD4D4D8)

// ---- Code blocks (fixed dark palette in both themes, like most editors)
val CodeBackground = Color(0xFF16161C)
val CodeHeader = Color(0xFF202029)
val CodeText = Color(0xFFE6E6EF)
val CodeKeyword = Color(0xFFC792EA)
val CodeString = Color(0xFFC3E88D)
val CodeComment = Color(0xFF7A7F99)
val CodeNumber = Color(0xFFF78C6C)
val CodeType = Color(0xFF82AAFF)

// Legacy template colours (referenced by older previews)
val Purple80 = Color(0xFFD0BCFF)
val PurpleGrey80 = Color(0xFFCCC2DC)
val Pink80 = Color(0xFFEFB8C8)
val Purple40 = Color(0xFF6650a4)
val PurpleGrey40 = Color(0xFF625b71)
val Pink40 = Color(0xFF7D5260)
