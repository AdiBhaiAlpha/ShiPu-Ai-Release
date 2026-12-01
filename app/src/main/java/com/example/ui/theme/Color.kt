package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// ShiPu AI CMYK Print-Ink Accent Palette (Matte, low-glare, eye-friendly CMYK gamut)
// Replaces harsh sRGB electric blue with calm process cyan-teal, dusty magenta, and warm ochre.
val BrandAccent = Color(0xFF569492)          // Muted CMYK Cyan-Teal Ink
val BrandAccentHover = Color(0xFF477E7C)     // Deep Cyan-Teal Ink
val BrandAccentDark = Color(0xFF3A6B69)      // Rich Process Teal
val BrandAccentLight = Color(0xFF83B5B3)     // Soft Celadon-Cyan Tint
val BrandAccentMuted = Color(0xFF3A6B69).copy(alpha = 0.24f)

// Process CMYK Atmospheric Accents (for morphing glass backdrops & subtle highlights)
val CmykCyanInk = Color(0xFF4E8C8E)          // Process Cyan (muted print ink)
val CmykMagentaInk = Color(0xFF965F76)       // Process Magenta (muted dusty plum-rose)
val CmykYellowInk = Color(0xFFC29754)        // Process Yellow (muted warm ochre)
val CmykSuccessInk = Color(0xFF5D9676)       // Muted Sage-Emerald Ink

// Brand Gold / Ochre Detail (Accents only, used with restraint)
val BrandGoldDetail = Color(0xFFC29754)

// Refined Dark Theme Neutrals (CMYK Key / Carbon Ink #121314)
val DarkBgPure = Color(0xFF111213)
val DarkSurface = Color(0xFF181A1C)
val DarkSurfaceElevated = Color(0xFF202225)
val DarkSurfaceVariant = Color(0xFF272A2E)
val DarkBorderSubtle = Color(0xFF2E3237)
val DarkBorderFocused = Color(0xFF569492)
val DarkTextPrimary = Color(0xFFF0EFEA)      // Warm print-paper ivory
val DarkTextSecondary = Color(0xFFA4A7AB)    // Neutral halftone gray
val DarkTextMuted = Color(0xFF707479)

// Chat Bubbles - Dark (Subtle tonal separation, low cognitive load)
val DarkUserBubble = Color(0xFF1F2326)
val DarkAssistantBubble = Color(0xFF151719)
val CodeBlockBg = Color(0xFF16181B)

// Light Theme Neutrals (Warm Print-Paper Off-White)
val LightBgPure = Color(0xFFF6F5F0)
val LightSurface = Color(0xFFFCFBF8)
val LightSurfaceElevated = Color(0xFFEFEDE6)
val LightSurfaceVariant = Color(0xFFE5E2DA)
val LightBorderSubtle = Color(0xFFE0DDD4)
val LightBorderFocused = Color(0xFF3A6B69)
val LightTextPrimary = Color(0xFF1A1B1D)
val LightTextSecondary = Color(0xFF52555A)
val LightTextMuted = Color(0xFF8C8F94)

// Chat Bubbles - Light
val LightUserBubble = Color(0xFFEAECE8)
val LightUserText = Color(0xFF1A1B1D)
val LightAssistantBubble = Color(0xFFFCFBF8)
