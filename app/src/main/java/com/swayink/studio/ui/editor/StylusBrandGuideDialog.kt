package com.swayink.studio.ui.editor

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.swayink.studio.i18n.LocalStrings
import com.swayink.studio.ui.theme.LocalStudioLayout
import com.swayink.studio.ui.theme.StudioBadge

private enum class StylusBrandBucket {
    SAMSUNG,
    XIAOMI,
    HONOR_HUAWEI,
    LENOVO_GENERIC
}

private data class BrandGuideItem(
    val bucket: StylusBrandBucket,
    val title: String,
    val body: String
)

private fun detectDeviceBrandBucket(): StylusBrandBucket {
    val maker = "${Build.MANUFACTURER} ${Build.BRAND}".lowercase()
    return when {
        "samsung" in maker -> StylusBrandBucket.SAMSUNG
        "xiaomi" in maker || "redmi" in maker || "poco" in maker -> StylusBrandBucket.XIAOMI
        "honor" in maker || "huawei" in maker -> StylusBrandBucket.HONOR_HUAWEI
        else -> StylusBrandBucket.LENOVO_GENERIC
    }
}

fun openStylusSystemSettings(context: Context) {
    val attempts = buildList {
        if (detectDeviceBrandBucket() == StylusBrandBucket.SAMSUNG) {
            add(
                Intent().apply {
                    setClassName(
                        "com.android.settings",
                        "com.android.settings.Settings\$SPenSettingsActivity"
                    )
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
            add(
                Intent("com.samsung.settings.SPEN_SETTINGS").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }
        add(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
        add(Intent(Settings.ACTION_SETTINGS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
        add(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    }
    for (intent in attempts) {
        val launched = runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        if (launched) return
    }
}

@Composable
fun StylusBrandGuideDialog(
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val s = LocalStrings.current
    val layout = LocalStudioLayout.current
    val context = LocalContext.current
    val detected = remember { detectDeviceBrandBucket() }

    val orderedItems = remember(s, detected) {
        val raw = listOf(
            BrandGuideItem(StylusBrandBucket.SAMSUNG, s.stylusGuideSamsungTitle, s.stylusGuideSamsungBody),
            BrandGuideItem(StylusBrandBucket.XIAOMI, s.stylusGuideXiaomiTitle, s.stylusGuideXiaomiBody),
            BrandGuideItem(StylusBrandBucket.HONOR_HUAWEI, s.stylusGuideHonorTitle, s.stylusGuideHonorBody),
            BrandGuideItem(StylusBrandBucket.LENOVO_GENERIC, s.stylusGuideLenovoTitle, s.stylusGuideLenovoBody)
        )
        raw.sortedByDescending { it.bucket == detected }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 620.dp)
                .heightIn(max = (layout.heightDp * 0.92f).dp)
                .padding(if (layout.isPhone) 12.dp else 20.dp),
            shape = RoundedCornerShape(28.dp),
            color = cs.surfaceContainerLow
        ) {
            Column(modifier = Modifier.padding(if (layout.isPhone) 16.dp else 22.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = s.stylusGuideTitle,
                            color = cs.onSurface,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = s.stylusGuideSubtitle,
                            color = cs.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, s.close, tint = cs.onSurfaceVariant)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    orderedItems.forEach { item ->
                        val isDevice = item.bucket == detected
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = if (isDevice) cs.primaryContainer.copy(alpha = 0.42f) else cs.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = item.title,
                                        color = cs.onSurface,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (isDevice) {
                                        StudioBadge(text = s.stylusGuideDetectedBadge, color = cs.primary)
                                    }
                                }
                                Text(
                                    text = item.body,
                                    color = cs.onSurfaceVariant,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = { openStylusSystemSettings(context) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = cs.primary,
                        contentColor = cs.onPrimary
                    ),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                ) {
                    Icon(Icons.Outlined.Settings, null, modifier = Modifier.size(18.dp))
                    Box(modifier = Modifier.padding(horizontal = 4.dp))
                    Text(s.stylusGuideOpenSettingsBtn, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Box(modifier = Modifier.padding(horizontal = 3.dp))
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, modifier = Modifier.size(15.dp))
                }
            }
        }
    }
}
