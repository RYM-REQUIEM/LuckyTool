package com.luckyzyx.luckytool.hook.scopes.camera.watermark

import android.annotation.SuppressLint
import com.highcapable.yukihookapi.hook.xposed.prefs.YukiHookPrefsBridge
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Configuration & native ColorOS 16/17 WatermarkMasterStyle JSON generator.
 *
 * Uses ColorOS's own baseImageSize=360 layout engine (the exact same pipeline used by
 * Hasselblad / Personalize / Text watermarks in OppoGallery2 & OplusCamera), which guarantees:
 * 1) Identical proportional scaling in BOTH portrait and landscape photos (zero shifting/clipping).
 * 2) Native editable watermark metadata so the system Gallery editor can edit/switch/remove it cleanly.
 * 3) Custom transparent PNG/JPG logo support loaded via hooked Gallery drawable loader (cache-busted by imgVersion).
 */
data class CustomWatermarkSettings(
    val enabled: Boolean = false,
    /** Target native style slot: "overlay" (text_style_1), "frame" (personalize_brand_1), or "both". */
    val slotMode: String = "both",
    /** Position for overlay mode: leftBottom, bottomHorCenter, rightBottom, leftTop, topHorCenter, rightTop, center */
    val position: String = "leftBottom",
    /** Layout: "row_both_sides", "row_img_left", "row_img_right", "col_img_top", "img_only" */
    val layoutMode: String = "row_both_sides",
    /** Whether to render custom logo/image 1 (Left / Primary) */
    val useCustomImage: Boolean = true,
    /** Whether to render custom logo/image 2 (Right) */
    val useCustomImageRight: Boolean = true,
    /** Cache-buster version string updated whenever the user picks image 1 */
    val imageVersion: String = "1",
    /** Cache-buster version string updated whenever the user picks image 2 */
    val imageRightVersion: String = "1",
    /** Custom image 1 width in baseImageSize=360 units (12..180) */
    val imageWidth: Int = 44,
    /** Custom image 1 height in baseImageSize=360 units (12..140) */
    val imageHeight: Int = 44,
    /** Custom image 2 (Right) width in baseImageSize=360 units (12..180) */
    val imageRightWidth: Int = 44,
    /** Custom image 2 (Right) height in baseImageSize=360 units (12..140) */
    val imageRightHeight: Int = 44,
    /** Horizontal margin from edge in baseImageSize=360 units (0..60) */
    val borderX: Int = 18,
    /** Vertical margin from edge in baseImageSize=360 units (0..60) */
    val borderY: Int = 18,
    /** Custom main title (blank = native device model textSource=0) */
    val titleText: String = "",
    /** Optional custom subtitle / signature */
    val subtitleText: String = "",
    /** Include camera EXIF lens/ISO/shutter info (textSource=1) */
    val showExif: Boolean = true,
    /** Include photo date/time (textSource=2) */
    val showDate: Boolean = false,
    /** Title text size in baseImageSize=360 units (6..24) */
    val textSize: Int = 11,
    /** Text hex color for overlay mode (e.g. #FFFFFF) */
    val textColor: String = "#FFFFFF",
    /** Text drop shadow for overlay legibility */
    val textShadow: Boolean = true,
    /** Frame background color (e.g. #FFFFFF or #111111) */
    val frameBgColor: String = "#FFFFFF",
    /** Frame text color (e.g. #000000 or #FFFFFF) */
    val frameTextColor: String = "#000000",
    /** Bottom frame height in baseImageSize=360 units (44..110) */
    val frameHeight: Int = 68,
)

object CustomWatermarkConfig {
    @SuppressLint("SdCardPath")
    const val LOGO_DIR = "/sdcard/Pictures/RequiemWatermark"
    @SuppressLint("SdCardPath")
    const val LOGO_PATH = "/sdcard/Pictures/RequiemWatermark/custom_logo.png"
    @SuppressLint("SdCardPath")
    const val LOGO_RIGHT_PATH = "/sdcard/Pictures/RequiemWatermark/custom_logo_right.png"
    const val LOGO_RES_PREFIX = "requiem_custom_wm_logo"
    const val LOGO_RIGHT_RES_PREFIX = "requiem_custom_wm_right"

    const val OVERLAY_STYLE_ASSET = "watermark_master_styles/text_style_1.json"
    const val HASSEL_OVERLAY_STYLE_ASSET = "watermark_master_styles/hassel_text_style_1.json"
    const val FRAME_STYLE_ASSET = "watermark_master_styles/personalize_brand_1.json"
    const val HASSEL_FRAME_STYLE_ASSET = "watermark_master_styles/hassel_style_1.json"

    fun load(prefs: YukiHookPrefsBridge): CustomWatermarkSettings = CustomWatermarkSettings(
        enabled = prefs.getBoolean("req_cwm_enabled", false),
        slotMode = prefs.getString("req_cwm_slot_mode", "both").ifBlank { "both" },
        position = prefs.getString("req_cwm_position", "leftBottom").ifBlank { "leftBottom" },
        layoutMode = prefs.getString("req_cwm_layout", "row_both_sides").ifBlank { "row_both_sides" },
        useCustomImage = prefs.getBoolean("req_cwm_use_image", true),
        useCustomImageRight = prefs.getBoolean("req_cwm_use_image_right", true),
        imageVersion = prefs.getString("req_cwm_img_ver", "1").ifBlank { "1" },
        imageRightVersion = prefs.getString("req_cwm_img2_ver", "1").ifBlank { "1" },
        imageWidth = prefs.getInt("req_cwm_img_w", 44).coerceIn(12, 180),
        imageHeight = prefs.getInt("req_cwm_img_h", 44).coerceIn(12, 140),
        imageRightWidth = prefs.getInt("req_cwm_img2_w", 44).coerceIn(12, 180),
        imageRightHeight = prefs.getInt("req_cwm_img2_h", 44).coerceIn(12, 140),
        borderX = prefs.getInt("req_cwm_border_x", 18).coerceIn(0, 60),
        borderY = prefs.getInt("req_cwm_border_y", 18).coerceIn(0, 60),
        titleText = prefs.getString("req_cwm_title", "").ifBlank {
            if (prefs.getBoolean("opcam_custom_wm_name_on", false)) {
                prefs.getString("opcam_custom_wm_name", "")
            } else ""
        },
        subtitleText = prefs.getString("req_cwm_subtitle", ""),
        showExif = prefs.getBoolean("req_cwm_show_exif", true),
        showDate = prefs.getBoolean("req_cwm_show_date", false),
        textSize = prefs.getInt("req_cwm_text_size", 11).coerceIn(6, 24),
        textColor = sanitizeHex(prefs.getString("req_cwm_text_color", "#FFFFFF"), "#FFFFFF"),
        textShadow = prefs.getBoolean("req_cwm_text_shadow", true),
        frameBgColor = sanitizeHex(prefs.getString("req_cwm_frame_bg", "#FFFFFF"), "#FFFFFF"),
        frameTextColor = sanitizeHex(prefs.getString("req_cwm_frame_fg", "#000000"), "#000000"),
        frameHeight = prefs.getInt("req_cwm_frame_h", 68).coerceIn(44, 110),
    )

    fun hasCustomLogoFile(): Boolean = runCatching {
        val f = File(LOGO_PATH)
        f.isFile && f.length() > 0L
    }.getOrDefault(false)

    fun hasCustomRightLogoFile(): Boolean = runCatching {
        val f = File(LOGO_RIGHT_PATH)
        f.isFile && f.length() > 0L
    }.getOrDefault(false)

    fun shouldInterceptAsset(assetName: String, s: CustomWatermarkSettings): Boolean {
        if (!s.enabled) return false
        if (!assetName.startsWith("watermark_master_styles/") || !assetName.endsWith(".json")) return false
        val styleId = assetName.substringAfterLast('/').removeSuffix(".json")
        return shouldInterceptStyleId(styleId, s)
    }

    fun shouldInterceptStyleId(styleId: String, s: CustomWatermarkSettings): Boolean {
        if (!s.enabled || styleId.isBlank()) return false
        return when (s.slotMode) {
            "overlay", "frame", "both" -> true
            else -> true
        }
    }

    private fun isOverlayStyleId(styleId: String): Boolean =
        styleId.contains("text_style", ignoreCase = true)

    fun buildJsonForAsset(assetName: String, s: CustomWatermarkSettings): String {
        val styleId = assetName.substringAfterLast('/').removeSuffix(".json")
        return buildJsonForStyleId(styleId, s)
    }

    fun buildJsonForStyleId(styleId: String, s: CustomWatermarkSettings): String {
        val useFrame = when (s.slotMode) {
            "overlay" -> false
            "frame" -> true
            else -> !isOverlayStyleId(styleId)
        }
        return if (useFrame) {
            buildFrameStyleJson(s, styleId)
        } else {
            buildOverlayStyleJson(s, styleId)
        }
    }

    /**
     * Generates a native overlay watermark JSON (`text_style_1` / `hassel_text_style_1`) placed directly
     * over the photo using ColorOS's baseImageSize=360 proportional coordinate system (portrait & landscape safe).
     */
    fun buildOverlayStyleJson(s: CustomWatermarkSettings, styleId: String = "text_style_1"): String {
        val logoName = "${LOGO_RES_PREFIX}_${s.imageVersion}"
        val logoRightName = "${LOGO_RIGHT_RES_PREFIX}_${s.imageRightVersion}"
        val hasImage = s.useCustomImage && hasCustomLogoFile()
        val hasRightImage = s.useCustomImageRight && hasCustomRightLogoFile()
        val imgOnly = s.layoutMode == "img_only"
        val isVertical = s.layoutMode == "col_img_top"
        val imgRight = s.layoutMode == "row_img_right"
        val bothSides = s.layoutMode == "row_both_sides"

        val textLines = buildTextElements(
            s = s,
            colorHex = s.textColor,
            withShadow = s.textShadow,
            alignCenter = isVertical || s.position.contains("Center", ignoreCase = true) || s.position == "center",
            alignRight = s.position.startsWith("right", ignoreCase = true) && !isVertical && !bothSides,
        )

        val maxImgH = maxOf(
            if (hasImage && (bothSides || !imgRight)) s.imageHeight else 0,
            if (hasRightImage && (bothSides || imgRight)) s.imageRightHeight else 0,
        )
        val estimatedTextH = if (imgOnly || textLines.length() == 0) 0 else (s.textSize * 2.5 + 8).toInt()
        val containerH = when {
            isVertical -> (if (hasImage) s.imageHeight + 6 else 0) + estimatedTextH
            else -> maxOf(maxImgH, estimatedTextH, 24)
        }.coerceAtLeast(24)

        val elements = JSONArray()

        // Horizontal alignment helper space when right-aligned or centered inside width=-1
        val isRightPos = s.position.startsWith("right", ignoreCase = true)
        val isCenterPos = s.position == "center" || s.position.contains("Center", ignoreCase = true)
        if (!isVertical && (isRightPos || isCenterPos)) {
            elements.put(
                JSONObject().apply {
                    put("id", 120)
                    put("visible", true)
                    put("editable", false)
                    put("content", JSONObject().put("type", "space"))
                    put("layoutWeight", 1)
                }
            )
        }

        val imgElem = if (hasImage) {
            JSONObject().apply {
                put("id", 101)
                put("visible", true)
                put("editable", false)
                put("content", JSONObject().apply {
                    put("type", "image")
                    put("bitmapSourceType", 1)
                    put("bitmap", LOGO_PATH)
                    put("bitmapResName", logoName)
                    put("width", s.imageWidth)
                    put("height", s.imageHeight)
                    put("scaleType", 3)
                })
                put("position", JSONObject().apply {
                    put("layoutGravity", if (isVertical) "topHorCenter" else "verticalCenter")
                    put("layoutGravityEnable", true)
                    put("leftMargin", if (imgRight && !imgOnly) 8 else 0)
                    put("rightMargin", if (!imgRight && !isVertical && !imgOnly) 8 else 0)
                    put("bottomMargin", if (isVertical && !imgOnly) 4 else 0)
                })
            }
        } else null

        val rightImgElem = if (hasRightImage && (bothSides || imgRight) && !isVertical && !imgOnly) {
            JSONObject().apply {
                put("id", 110)
                put("visible", true)
                put("editable", false)
                put("content", JSONObject().apply {
                    put("type", "image")
                    put("bitmapSourceType", 1)
                    put("bitmap", LOGO_RIGHT_PATH)
                    put("bitmapResName", logoRightName)
                    put("width", s.imageRightWidth)
                    put("height", s.imageRightHeight)
                    put("scaleType", 3)
                })
                put("position", JSONObject().apply {
                    put("layoutGravity", "verticalCenter")
                    put("layoutGravityEnable", true)
                    put("leftMargin", 8)
                })
            }
        } else null

        val textGroupElem = if (!imgOnly && textLines.length() > 0) {
            JSONObject().apply {
                put("id", 102)
                put("visible", true)
                put("editable", false)
                put("content", JSONObject().apply {
                    put("type", "elements")
                    put("orientation", 1)
                })
                put("position", JSONObject().apply {
                    put("layoutGravity", if (isVertical) "bottomHorCenter" else "verticalCenter")
                    put("layoutGravityEnable", true)
                })
                put("elements", textLines)
            }
        } else null

        when {
            bothSides -> {
                imgElem?.let { elements.put(it) }
                textGroupElem?.let { elements.put(it) }
                rightImgElem?.let { elements.put(it) }
            }
            imgRight -> {
                textGroupElem?.let { elements.put(it) }
                (rightImgElem ?: imgElem)?.let { elements.put(it) }
            }
            else -> {
                imgElem?.let { elements.put(it) }
                textGroupElem?.let { elements.put(it) }
            }
        }

        if (!isVertical && isCenterPos) {
            elements.put(
                JSONObject().apply {
                    put("id", 121)
                    put("visible", true)
                    put("editable", false)
                    put("content", JSONObject().put("type", "space"))
                    put("layoutWeight", 1)
                }
            )
        }

        // Map user gravity into valid ColorOS bitmap position gravity
        val bitmapGravity = when (s.position) {
            "leftBottom", "rightBottom", "leftTop", "rightTop", "center" -> s.position
            "bottomHorCenter" -> "leftBottom"
            "topHorCenter" -> "leftTop"
            else -> "leftBottom"
        }

        val bitmapObj = JSONObject().apply {
            put("direction", 4) // 4 = overlay on image
            put("orientation", if (isVertical) 1 else 0)
            put("position", JSONObject().apply {
                put("borderX", s.borderX)
                put("borderY", s.borderY)
                put("gravity", bitmapGravity)
            })
            put("width", -1)
            put("height", containerH)
            put("elements", elements)
        }

        return JSONObject().apply {
            put("styleId", styleId)
            put("baseImageSize", 360)
            put("size", JSONObject().apply {
                put("leftMargin", 0)
                put("topMargin", 0)
                put("rightMargin", 0)
                put("bottomMargin", 0)
            })
            put("imageOffset", JSONObject().apply {
                put("startX", 0)
                put("startY", 0)
            })
            put("bitmaps", JSONArray().put(bitmapObj))
        }.toString(2)
    }

    /**
     * Generates a native frame watermark JSON (`personalize_brand_1`) with a customizable bottom bar
     * (and subtle side/top border), custom logo, title, subtitle, EXIF & date.
     */
    fun buildFrameStyleJson(s: CustomWatermarkSettings, styleId: String = "personalize_brand_1"): String {
        val logoName = "${LOGO_RES_PREFIX}_${s.imageVersion}"
        val logoRightName = "${LOGO_RIGHT_RES_PREFIX}_${s.imageRightVersion}"
        val hasImage = s.useCustomImage && hasCustomLogoFile()
        val hasRightImage = s.useCustomImageRight && hasCustomRightLogoFile()
        val imgOnly = s.layoutMode == "img_only"
        val imgRight = s.layoutMode == "row_img_right"
        val isVertical = s.layoutMode == "col_img_top"
        val bothSides = s.layoutMode == "row_both_sides"

        val textLines = buildTextElements(
            s = s,
            colorHex = s.frameTextColor,
            withShadow = false,
            alignCenter = isVertical || bothSides,
            alignRight = false,
        )

        val elements = JSONArray()
        val imgElem = if (hasImage) {
            val maxH = (s.frameHeight - 14).coerceAtLeast(18)
            val clampedH = s.imageHeight.coerceAtMost(maxH)
            val ratio = if (s.imageHeight > 0) clampedH.toFloat() / s.imageHeight.toFloat() else 1f
            val clampedW = (s.imageWidth * ratio).toInt().coerceIn(16, 160)
            JSONObject().apply {
                put("id", 101)
                put("visible", true)
                put("editable", false)
                put("content", JSONObject().apply {
                    put("type", "image")
                    put("bitmapSourceType", 1)
                    put("bitmap", LOGO_PATH)
                    put("bitmapResName", logoName)
                    put("width", clampedW)
                    put("height", clampedH)
                    put("scaleType", 3)
                })
                put("position", JSONObject().apply {
                    put("layoutGravity", if (isVertical) "topHorCenter" else "verticalCenter")
                    put("layoutGravityEnable", true)
                    put("leftMargin", if (imgRight) 10 else 18)
                    put("rightMargin", if (imgRight) 18 else 10)
                })
            }
        } else null

        val rightImgElem = if (hasRightImage && (bothSides || imgRight) && !isVertical && !imgOnly) {
            val maxH = (s.frameHeight - 14).coerceAtLeast(18)
            val clampedH = s.imageRightHeight.coerceAtMost(maxH)
            val ratio = if (s.imageRightHeight > 0) clampedH.toFloat() / s.imageRightHeight.toFloat() else 1f
            val clampedW = (s.imageRightWidth * ratio).toInt().coerceIn(16, 160)
            JSONObject().apply {
                put("id", 110)
                put("visible", true)
                put("editable", false)
                put("content", JSONObject().apply {
                    put("type", "image")
                    put("bitmapSourceType", 1)
                    put("bitmap", LOGO_RIGHT_PATH)
                    put("bitmapResName", logoRightName)
                    put("width", clampedW)
                    put("height", clampedH)
                    put("scaleType", 3)
                })
                put("position", JSONObject().apply {
                    put("layoutGravity", "verticalCenter")
                    put("layoutGravityEnable", true)
                    put("leftMargin", 10)
                    put("rightMargin", 18)
                })
            }
        } else null

        val textGroupElem = if (!imgOnly && textLines.length() > 0) {
            JSONObject().apply {
                put("id", 102)
                put("visible", true)
                put("editable", false)
                put("content", JSONObject().apply {
                    put("type", "elements")
                    put("orientation", 1)
                })
                put("position", JSONObject().apply {
                    put("layoutGravity", if (isVertical) "bottomHorCenter" else "verticalCenter")
                    put("layoutGravityEnable", true)
                    put("leftMargin", if (!hasImage || imgRight) 18 else 4)
                    put("rightMargin", if (bothSides && hasRightImage) 4 else 18)
                })
                put("elements", textLines)
            }
        } else null

        when {
            bothSides -> {
                imgElem?.let { elements.put(it) }
                elements.put(JSONObject().apply {
                    put("id", 120); put("visible", true); put("editable", false)
                    put("content", JSONObject().put("type", "space")); put("layoutWeight", 1)
                })
                textGroupElem?.let { elements.put(it) }
                elements.put(JSONObject().apply {
                    put("id", 121); put("visible", true); put("editable", false)
                    put("content", JSONObject().put("type", "space")); put("layoutWeight", 1)
                })
                rightImgElem?.let { elements.put(it) }
            }
            imgRight -> {
                textGroupElem?.let { elements.put(it) }
                elements.put(
                    JSONObject().apply {
                        put("id", 120)
                        put("visible", true)
                        put("editable", false)
                        put("content", JSONObject().put("type", "space"))
                        put("layoutWeight", 1)
                    }
                )
                (rightImgElem ?: imgElem)?.let { elements.put(it) }
            }
            else -> {
                imgElem?.let { elements.put(it) }
                textGroupElem?.let { elements.put(it) }
            }
        }

        val frameBitmap = JSONObject().apply {
            put("direction", 3) // 3 = bottom frame bar
            put("orientation", if (isVertical) 1 else 0)
            put("position", JSONObject().apply {
                put("borderX", 0)
                put("borderY", 0)
                put("gravity", "center")
            })
            put("width", -1)
            put("height", s.frameHeight)
            put("elements", elements)
        }

        return JSONObject().apply {
            put("styleId", styleId)
            put("baseImageSize", 360)
            put("size", JSONObject().apply {
                put("leftMargin", 0)
                put("topMargin", 0)
                put("rightMargin", 0)
                put("bottomMargin", s.frameHeight)
            })
            put("imageOffset", JSONObject().apply {
                put("startX", 0)
                put("startY", 0)
            })
            put("background", JSONObject().apply {
                put("backgroundType", 0)
                put("color", s.frameBgColor)
            })
            put("bitmaps", JSONArray().put(frameBitmap))
        }.toString(2)
    }

    private fun buildTextElements(
        s: CustomWatermarkSettings,
        colorHex: String,
        withShadow: Boolean,
        alignCenter: Boolean,
        alignRight: Boolean,
    ): JSONArray {
        val arr = JSONArray()
        val gravity = when {
            alignCenter -> "horCenter"
            alignRight -> "rightTop"
            else -> "leftTop"
        }

        // Line 1: Custom Title (textSource=-1 literal content/displayContent) or Device Model (textSource=0)
        arr.put(
            makeTextElement(
                id = 103,
                textSource = if (s.titleText.isNotBlank()) -1 else 0,
                literalContent = s.titleText.takeIf { it.isNotBlank() },
                textSize = s.textSize.toDouble(),
                fontWeight = 700,
                colorHex = colorHex,
                alpha = 1.0,
                withShadow = withShadow,
                gravity = gravity,
                topMargin = 0.0,
            )
        )

        val subSize = (s.textSize * 0.78).coerceAtLeast(6.5)

        // Line 2 (optional): Custom Subtitle (textSource=-1 literal)
        if (s.subtitleText.isNotBlank()) {
            arr.put(
                makeTextElement(
                    id = 104,
                    textSource = -1,
                    literalContent = s.subtitleText,
                    textSize = subSize,
                    fontWeight = 500,
                    colorHex = colorHex,
                    alpha = 0.88,
                    withShadow = withShadow,
                    gravity = gravity,
                    topMargin = 2.0,
                )
            )
        }

        // Line 3 (optional): EXIF lens parameters (textSource=1)
        if (s.showExif) {
            arr.put(
                makeTextElement(
                    id = 105,
                    textSource = 1,
                    literalContent = null,
                    textSize = subSize,
                    fontWeight = 500,
                    colorHex = colorHex,
                    alpha = 0.82,
                    withShadow = withShadow,
                    gravity = gravity,
                    topMargin = 2.0,
                )
            )
        }

        // Line 4 (optional): Date & Time (textSource=2)
        if (s.showDate) {
            arr.put(
                makeTextElement(
                    id = 106,
                    textSource = 2,
                    literalContent = null,
                    textSize = subSize,
                    fontWeight = 400,
                    colorHex = colorHex,
                    alpha = 0.76,
                    withShadow = withShadow,
                    gravity = gravity,
                    topMargin = 1.5,
                )
            )
        }

        return arr
    }

    private fun makeTextElement(
        id: Int,
        textSource: Int,
        literalContent: String?,
        textSize: Double,
        fontWeight: Int,
        colorHex: String,
        alpha: Double,
        withShadow: Boolean,
        gravity: String,
        topMargin: Double,
    ): JSONObject {
        val content = JSONObject().apply {
            put("type", "text")
            put("textSource", textSource)
            if (literalContent != null) {
                put("content", literalContent)
                put("displayContent", literalContent)
            }
        }
        val paint = JSONObject().apply {
            put("fontType", 0)
            put("fontName", "OplusSans")
            put("font", "/system/fonts/SysSans-En-Regular.ttf")
            put("fontFileType", 1)
            put("fontWeight", fontWeight)
            put("textSize", textSize)
            put("letterSpacing", 0.02)
            put("lineHeight", textSize * 1.2)
            put("alpha", alpha)
            put("colors", JSONArray().put(colorHex))
            put("gradientType", -1)
            if (withShadow) {
                put("withShadow", true)
                put("shadowValues", JSONArray().put(1.2).put(0).put(0.5))
                put("shadowColor", "#75000000")
            }
        }
        val pos = JSONObject().apply {
            put("layoutGravity", gravity)
            put("layoutGravityEnable", true)
            put("topMargin", topMargin)
        }
        return JSONObject().apply {
            put("id", id)
            put("visible", true)
            put("editable", true)
            put("content", content)
            put("paint", paint)
            put("position", pos)
        }
    }

    private fun sanitizeHex(raw: String, fallback: String): String {
        val s = raw.trim()
        return if (Regex("^#([0-9a-fA-F]{6}|[0-9a-fA-F]{8})$").matches(s)) s else fallback
    }
}
