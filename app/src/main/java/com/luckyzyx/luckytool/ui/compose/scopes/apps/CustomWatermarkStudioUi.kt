package com.luckyzyx.luckytool.ui.compose.scopes.apps

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.hook.scopes.camera.watermark.CustomWatermarkConfig
import com.luckyzyx.luckytool.utils.PrefState
import java.io.File
import java.io.FileOutputStream

@Composable
fun CustomWatermarkImagePickerCard(
    state: PrefState,
    isRightSlot: Boolean = false,
) {
    val context = LocalContext.current
    val verKey = if (isRightSlot) "req_cwm_img2_ver" else "req_cwm_img_ver"
    val wKey = if (isRightSlot) "req_cwm_img2_w" else "req_cwm_img_w"
    val hKey = if (isRightSlot) "req_cwm_img2_h" else "req_cwm_img_h"
    val enableKey = if (isRightSlot) "req_cwm_use_image_right" else "req_cwm_use_image"
    val filePath = if (isRightSlot) CustomWatermarkConfig.LOGO_RIGHT_PATH else CustomWatermarkConfig.LOGO_PATH
    val titleRes = if (isRightSlot) R.string.cwm_pick_image_right else R.string.cwm_pick_image

    val imgVer by state.stringFlow(verKey, "1").collectAsStateWithLifecycle()
    var reloadNonce by remember { mutableIntStateOf(0) }

    val logoBitmap = remember(imgVer, reloadNonce, filePath) {
        val f = File(filePath)
        if (f.isFile && f.length() > 0L) BitmapFactory.decodeFile(f.absolutePath) else null
    }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val dir = File(CustomWatermarkConfig.LOGO_DIR).apply { mkdirs() }
            File(dir, ".nomedia").apply { if (!exists()) createNewFile() }
            val bmp = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                ?: error("Cannot decode image")
            val maxDim = 1024
            val scaled = if (bmp.width > maxDim || bmp.height > maxDim) {
                val ratio = minOf(maxDim.toFloat() / bmp.width, maxDim.toFloat() / bmp.height)
                Bitmap.createScaledBitmap(
                    bmp,
                    (bmp.width * ratio).toInt().coerceAtLeast(1),
                    (bmp.height * ratio).toInt().coerceAtLeast(1),
                    true,
                )
            } else bmp
            val outFile = File(filePath)
            FileOutputStream(outFile).use { fos ->
                scaled.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
            outFile.setReadable(true, false)
            val aspect = scaled.width.toFloat() / scaled.height.coerceAtLeast(1).toFloat()
            val curH = state.getInt(hKey, 44).coerceIn(16, 120)
            val newW = (curH * aspect).toInt().coerceIn(16, 160)
            state.set(wKey, newW)
            state.set(verKey, System.currentTimeMillis().toString())
            state.set(enableKey, true)
            reloadNonce++
            Toast.makeText(context, "PNG saved (${scaled.width}x${scaled.height})", Toast.LENGTH_SHORT).show()
        }.onFailure { err ->
            Toast.makeText(context, "Error: ${err.message}", Toast.LENGTH_LONG).show()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (logoBitmap != null) {
                    Image(
                        bitmap = logoBitmap.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize().padding(4.dp),
                        contentScale = ContentScale.Fit,
                    )
                } else {
                    Text(
                        if (isRightSlot) "PNG 2" else "PNG 1",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(titleRes),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = if (logoBitmap != null) {
                        stringResource(R.string.cwm_pick_image_loaded, logoBitmap.width, logoBitmap.height)
                    } else {
                        stringResource(R.string.cwm_pick_image_empty)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { picker.launch("image/*") },
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(titleRes), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (logoBitmap != null) {
                OutlinedButton(
                    onClick = {
                        runCatching { File(filePath).delete() }
                        state.set(verKey, System.currentTimeMillis().toString())
                        reloadNonce++
                    },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(stringResource(R.string.cwm_clear_image), maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun CustomWatermarkLivePreviewCard(state: PrefState) {
    val slotMode by state.stringFlow("req_cwm_slot_mode", "both").collectAsStateWithLifecycle()
    val position by state.stringFlow("req_cwm_position", "bottomHorCenter").collectAsStateWithLifecycle()
    val layoutMode by state.stringFlow("req_cwm_layout", "row_both_sides").collectAsStateWithLifecycle()
    val useImage by state.booleanFlow("req_cwm_use_image", true).collectAsStateWithLifecycle()
    val useImageRight by state.booleanFlow("req_cwm_use_image_right", true).collectAsStateWithLifecycle()
    val imgVer by state.stringFlow("req_cwm_img_ver", "1").collectAsStateWithLifecycle()
    val img2Ver by state.stringFlow("req_cwm_img2_ver", "1").collectAsStateWithLifecycle()
    val imgW by state.intFlow("req_cwm_img_w", 44).collectAsStateWithLifecycle()
    val imgH by state.intFlow("req_cwm_img_h", 44).collectAsStateWithLifecycle()
    val img2W by state.intFlow("req_cwm_img2_w", 44).collectAsStateWithLifecycle()
    val img2H by state.intFlow("req_cwm_img2_h", 44).collectAsStateWithLifecycle()
    val borderX by state.intFlow("req_cwm_border_x", 18).collectAsStateWithLifecycle()
    val borderY by state.intFlow("req_cwm_border_y", 18).collectAsStateWithLifecycle()
    val title by state.stringFlow("req_cwm_title", "").collectAsStateWithLifecycle()
    val customDevNameOn by state.booleanFlow("opcam_custom_wm_name_on", false).collectAsStateWithLifecycle()
    val customDevName by state.stringFlow("opcam_custom_wm_name", "").collectAsStateWithLifecycle()
    val subtitle by state.stringFlow("req_cwm_subtitle", "").collectAsStateWithLifecycle()
    val showExif by state.booleanFlow("req_cwm_show_exif", true).collectAsStateWithLifecycle()
    val showDate by state.booleanFlow("req_cwm_show_date", false).collectAsStateWithLifecycle()
    val textSize by state.intFlow("req_cwm_text_size", 11).collectAsStateWithLifecycle()
    val textColorHex by state.stringFlow("req_cwm_text_color", "#FFFFFF").collectAsStateWithLifecycle()
    val frameBgHex by state.stringFlow("req_cwm_frame_bg", "#FFFFFF").collectAsStateWithLifecycle()
    val frameFgHex by state.stringFlow("req_cwm_frame_fg", "#000000").collectAsStateWithLifecycle()

    val logoLeft = remember(imgVer) {
        val f = File(CustomWatermarkConfig.LOGO_PATH)
        if (f.isFile && f.length() > 0L) BitmapFactory.decodeFile(f.absolutePath) else null
    }
    val logoRight = remember(img2Ver) {
        val f = File(CustomWatermarkConfig.LOGO_RIGHT_PATH)
        if (f.isFile && f.length() > 0L) BitmapFactory.decodeFile(f.absolutePath) else null
    }
    val resolvedTitle = title.ifBlank {
        if (customDevNameOn && customDevName.isNotBlank()) customDevName else "OnePlus 13R"
    }
    val overlayFg = parseComposeColor(textColorHex, Color.White)
    val frameBg = parseComposeColor(frameBgHex, Color.White)
    val frameFg = parseComposeColor(frameFgHex, Color.Black)
    val isFramePreview = slotMode == "frame"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.cwm_preview_title),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(modifier = Modifier.weight(0.42f), horizontalAlignment = Alignment.CenterHorizontally) {
                WatermarkPreviewFrame(
                    aspectRatio = 0.75f,
                    isFrameMode = isFramePreview,
                    position = position,
                    layoutMode = layoutMode,
                    logoLeft = if (useImage) logoLeft else null,
                    logoRight = if (useImageRight) logoRight else null,
                    imgW = imgW,
                    imgH = imgH,
                    img2W = img2W,
                    img2H = img2H,
                    borderX = borderX,
                    borderY = borderY,
                    title = resolvedTitle,
                    subtitle = subtitle,
                    showExif = showExif,
                    showDate = showDate,
                    textSize = textSize,
                    fgColor = if (isFramePreview) frameFg else overlayFg,
                    frameBgColor = frameBg,
                )
                Spacer(Modifier.height(4.dp))
                Text(stringResource(R.string.cwm_preview_portrait), style = MaterialTheme.typography.labelSmall)
            }
            Column(modifier = Modifier.weight(0.58f), horizontalAlignment = Alignment.CenterHorizontally) {
                WatermarkPreviewFrame(
                    aspectRatio = 1.33f,
                    isFrameMode = isFramePreview,
                    position = position,
                    layoutMode = layoutMode,
                    logoLeft = if (useImage) logoLeft else null,
                    logoRight = if (useImageRight) logoRight else null,
                    imgW = imgW,
                    imgH = imgH,
                    img2W = img2W,
                    img2H = img2H,
                    borderX = borderX,
                    borderY = borderY,
                    title = resolvedTitle,
                    subtitle = subtitle,
                    showExif = showExif,
                    showDate = showDate,
                    textSize = textSize,
                    fgColor = if (isFramePreview) frameFg else overlayFg,
                    frameBgColor = frameBg,
                )
                Spacer(Modifier.height(4.dp))
                Text(stringResource(R.string.cwm_preview_landscape), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun WatermarkPreviewFrame(
    aspectRatio: Float,
    isFrameMode: Boolean,
    position: String,
    layoutMode: String,
    logoLeft: Bitmap?,
    logoRight: Bitmap?,
    imgW: Int,
    imgH: Int,
    img2W: Int,
    img2H: Int,
    borderX: Int,
    borderY: Int,
    title: String,
    subtitle: String,
    showExif: Boolean,
    showDate: Boolean,
    textSize: Int,
    fgColor: Color,
    frameBgColor: Color,
) {
    val photoBrush = Brush.linearGradient(listOf(Color(0xFF1A2A44), Color(0xFF2E4968), Color(0xFF141824)))
    val scale = 0.34f
    val padX = (borderX * scale).dp
    val padY = (borderY * scale).dp
    val scaledW = (imgW * scale).coerceIn(10f, 48f).dp
    val scaledH = (imgH * scale).coerceIn(10f, 40f).dp
    val scaledW2 = (img2W * scale).coerceIn(10f, 48f).dp
    val scaledH2 = (img2H * scale).coerceIn(10f, 40f).dp
    val titleSp = (textSize * 0.55f).coerceIn(5.5f, 12f).sp
    val subSp = (textSize * 0.43f).coerceIn(4.5f, 9.5f).sp

    val wmContent: @Composable () -> Unit = {
        val leftImgPart: @Composable () -> Unit = {
            if (logoLeft != null) {
                Image(
                    bitmap = logoLeft.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.size(width = scaledW, height = scaledH),
                    contentScale = ContentScale.Fit,
                )
            }
        }
        val rightImgPart: @Composable () -> Unit = {
            if (logoRight != null) {
                Image(
                    bitmap = logoRight.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.size(width = scaledW2, height = scaledH2),
                    contentScale = ContentScale.Fit,
                )
            }
        }
        val textPart: @Composable () -> Unit = {
            if (layoutMode != "img_only") {
                Column(
                    horizontalAlignment = when {
                        layoutMode == "col_img_top" || layoutMode == "row_both_sides" || position.contains("Center", true) || position == "center" -> Alignment.CenterHorizontally
                        position.startsWith("right", true) -> Alignment.End
                        else -> Alignment.Start
                    }
                ) {
                    Text(title, color = fgColor, fontSize = titleSp, fontWeight = FontWeight.Bold, maxLines = 1, lineHeight = titleSp)
                    if (subtitle.isNotBlank()) {
                        Text(subtitle, color = fgColor.copy(alpha = 0.85f), fontSize = subSp, maxLines = 1, lineHeight = subSp)
                    }
                    if (showExif) {
                        Text("24mm  f/1.8  1/120s  ISO100", color = fgColor.copy(alpha = 0.8f), fontSize = subSp, maxLines = 1, lineHeight = subSp)
                    }
                    if (showDate) {
                        Text("2026.12.13 22:30", color = fgColor.copy(alpha = 0.72f), fontSize = subSp, maxLines = 1, lineHeight = subSp)
                    }
                }
            }
        }
        when (layoutMode) {
            "img_only" -> leftImgPart()
            "col_img_top" -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                leftImgPart()
                Spacer(Modifier.height(2.dp))
                textPart()
            }
            "row_both_sides" -> Row(verticalAlignment = Alignment.CenterVertically) {
                leftImgPart()
                if (logoLeft != null) Spacer(Modifier.width(4.dp))
                textPart()
                if (logoRight != null) Spacer(Modifier.width(4.dp))
                rightImgPart()
            }
            "row_img_right" -> Row(verticalAlignment = Alignment.CenterVertically) {
                textPart()
                if (logoRight != null || logoLeft != null) Spacer(Modifier.width(4.dp))
                if (logoRight != null) rightImgPart() else leftImgPart()
            }
            else -> Row(verticalAlignment = Alignment.CenterVertically) {
                leftImgPart()
                if (logoLeft != null) Spacer(Modifier.width(4.dp))
                textPart()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(aspectRatio)
                .background(photoBrush),
        ) {
            if (!isFrameMode) {
                val align = when (position) {
                    "bottomHorCenter" -> Alignment.BottomCenter
                    "rightBottom" -> Alignment.BottomEnd
                    "leftTop" -> Alignment.TopStart
                    "topHorCenter" -> Alignment.TopCenter
                    "rightTop" -> Alignment.TopEnd
                    "center" -> Alignment.Center
                    else -> Alignment.BottomStart
                }
                Box(
                    modifier = Modifier
                        .align(align)
                        .padding(horizontal = padX, vertical = padY),
                ) {
                    wmContent()
                }
            }
        }
        if (isFrameMode) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(frameBgColor)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                wmContent()
            }
        }
    }
}

private fun parseComposeColor(hex: String, fallback: Color): Color = runCatching {
    Color(AndroidColor.parseColor(hex.trim()))
}.getOrDefault(fallback)
