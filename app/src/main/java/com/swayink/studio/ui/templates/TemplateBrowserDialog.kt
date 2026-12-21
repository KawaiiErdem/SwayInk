package com.swayink.studio.ui.templates

import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.swayink.studio.community.CommunityClient
import com.swayink.studio.community.CommunityConfig
import com.swayink.studio.core.engine.SPenSettings
import com.swayink.studio.templates.DrawingTemplate
import com.swayink.studio.templates.OfflineTemplateLibrary
import com.swayink.studio.templates.TemplateCatalogClient
import com.swayink.studio.templates.TemplateCategory
import com.swayink.studio.templates.TemplateSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private object AndroidTemplateThumbCache {
    val cache = LruCache<String, ImageBitmap>(120)
}

@Composable
fun TemplateBrowserDialog(
    settings: SPenSettings,
    onUpdateCatalogUrl: (String) -> Unit,
    onOpenTemplate: (title: String, pngBytes: ByteArray, width: Int, height: Int) -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val catalogClient = remember { TemplateCatalogClient() }
    val communityClient = remember { CommunityClient() }
    val config = remember(settings.communitySupabaseUrl, settings.communitySupabaseAnonKey) {
        CommunityConfig(settings.resolvedCommunitySupabaseUrl(), settings.resolvedCommunitySupabaseAnonKey())
    }

    var selectedTab by remember { mutableIntStateOf(0) } // 0: Offline 500, 1: Online PD/CC0, 2: Community
    var selectedCategory by remember { mutableStateOf(TemplateCategory.ALL) }
    var searchQuery by remember { mutableStateOf("") }
    var onlineTemplates by remember { mutableStateOf<List<DrawingTemplate>>(emptyList()) }
    var communityTemplates by remember { mutableStateOf<List<DrawingTemplate>>(emptyList()) }
    var isLoadingRemote by remember { mutableStateOf(false) }
    var isOpeningId by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var showCatalogUrlDialog by remember { mutableStateOf(false) }

    suspend fun loadRemote(forceCommunity: Boolean) {
        isLoadingRemote = true
        errorMsg = null
        try {
            if (forceCommunity || selectedTab == 2) {
                communityTemplates = catalogClient.fetchCommunityTemplates(config)
            } else {
                onlineTemplates = catalogClient.fetchOnlineTemplates(config, settings.templateCatalogUrl)
            }
        } catch (t: Throwable) {
            errorMsg = t.message ?: "Şablonlar yüklenemedi."
        } finally {
            isLoadingRemote = false
        }
    }

    LaunchedEffect(selectedTab, settings.templateCatalogUrl) {
        if (selectedTab == 1 && onlineTemplates.isEmpty()) {
            loadRemote(forceCommunity = false)
        } else if (selectedTab == 2 && communityTemplates.isEmpty()) {
            loadRemote(forceCommunity = true)
        }
    }

    val offlineAll = remember { OfflineTemplateLibrary.all }
    val activeList = remember(selectedTab, selectedCategory, searchQuery, offlineAll, onlineTemplates, communityTemplates) {
        val base = when (selectedTab) {
            0 -> offlineAll
            1 -> onlineTemplates
            else -> communityTemplates
        }
        val q = searchQuery.trim().lowercase()
        base.filter { tpl ->
            val catOk = selectedCategory == TemplateCategory.ALL || tpl.category == selectedCategory
            val qOk = q.isEmpty() ||
                tpl.titleTr.lowercase().contains(q) ||
                tpl.category.labelTr.lowercase().contains(q) ||
                tpl.tags.any { it.lowercase().contains(q) }
            catOk && qOk
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .widthIn(max = 760.dp)
                .heightIn(max = 780.dp),
            shape = RoundedCornerShape(24.dp),
            color = cs.surfaceContainerLow
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Hazır Şablonlar", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = cs.onSurface)
                        Text(
                            "500 çevrimdışı vektör + telifsiz çevrimiçi katalog + topluluk şablonları",
                            fontSize = 12.sp,
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { showCatalogUrlDialog = true }) {
                        Icon(Icons.Outlined.Link, "Katalog Domain", tint = cs.onSurfaceVariant)
                    }
                    if (selectedTab != 0) {
                        IconButton(onClick = { scope.launch { loadRemote(selectedTab == 2) } }) {
                            Icon(Icons.Outlined.Refresh, "Yenile", tint = cs.onSurfaceVariant)
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, "Kapat", tint = cs.onSurfaceVariant)
                    }
                }

                // Source tabs
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        label = { Text("Çevrimdışı (${offlineAll.size})") }
                    )
                    FilterChip(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        label = { Text("Çevrimiçi Telifsiz") }
                    )
                    FilterChip(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        label = { Text("Topluluk Şablonları") }
                    )
                }

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Şablon ara (ör. anime, kedi, mandala, ev, perspektif)...") },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                // Categories
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TemplateCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat.labelTr, fontSize = 12.sp) }
                        )
                    }
                }

                if (errorMsg != null) {
                    Text(errorMsg!!, color = cs.error, fontSize = 12.sp)
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        isLoadingRemote && activeList.isEmpty() -> {
                            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                        }
                        activeList.isEmpty() -> {
                            Text(
                                text = when (selectedTab) {
                                    1 -> "Bu kategoride çevrimiçi telifsiz şablon bulunamadı."
                                    2 -> "Henüz onaylı topluluk şablonu yok. Paylaşırken 'Şablon olarak gönder'i açabilirsin."
                                    else -> "Aramayla eşleşen şablon bulunamadı."
                                },
                                color = cs.onSurfaceVariant,
                                fontSize = 13.sp,
                                modifier = Modifier.align(Alignment.Center).padding(20.dp)
                            )
                        }
                        else -> {
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(minSize = 132.dp),
                                contentPadding = PaddingValues(vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(activeList, key = { it.id }) { tpl ->
                                    AndroidTemplateCard(
                                        template = tpl,
                                        isOpening = isOpeningId == tpl.id,
                                        communityClient = communityClient,
                                        onClick = {
                                            if (isOpeningId != null) return@AndroidTemplateCard
                                            isOpeningId = tpl.id
                                            scope.launch {
                                                val bytes = withContext(Dispatchers.IO) {
                                                    if (tpl.source == TemplateSource.OFFLINE) {
                                                        TemplateVectorRenderer.renderTemplatePngBytes(tpl, 1024, 1024)
                                                    } else {
                                                        tpl.imageUrl?.let { communityClient.downloadBytes(it) }
                                                    }
                                                }
                                                isOpeningId = null
                                                if (bytes != null && bytes.isNotEmpty()) {
                                                    onOpenTemplate(tpl.titleTr, bytes, tpl.canvasWidth, tpl.canvasHeight)
                                                } else {
                                                    errorMsg = "Şablon indirilemedi."
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCatalogUrlDialog) {
        var urlText by remember { mutableStateOf(settings.templateCatalogUrl) }
        Dialog(onDismissRequest = { showCatalogUrlDialog = false }) {
            Surface(shape = RoundedCornerShape(20.dp), color = cs.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Özel Şablon Alan Adı / Katalog", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text(
                        "Boş bırakılırsa varsayılan SwayInk telifsiz kataloğu kullanılır. Kendi domain JSON adresini bağlayabilirsin (ör. https://templates.alanadin.com/catalog.json).",
                        fontSize = 12.sp,
                        color = cs.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = urlText,
                        onValueChange = { urlText = it },
                        label = { Text("Katalog JSON URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { showCatalogUrlDialog = false }) { Text("İptal") }
                        Spacer(Modifier.width(6.dp))
                        Button(onClick = {
                            onUpdateCatalogUrl(urlText.trim())
                            onlineTemplates = emptyList()
                            showCatalogUrlDialog = false
                        }) { Text("Kaydet") }
                    }
                }
            }
        }
    }
}

@Composable
private fun AndroidTemplateCard(
    template: DrawingTemplate,
    isOpening: Boolean,
    communityClient: CommunityClient,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    var thumb by remember(template.id) { mutableStateOf(AndroidTemplateThumbCache.cache.get(template.id)) }

    LaunchedEffect(template.id) {
        if (thumb == null) {
            val loaded = withContext(Dispatchers.IO) {
                if (template.source == TemplateSource.OFFLINE) {
                    val bmp = TemplateVectorRenderer.renderToBitmap(
                        ops = template.buildOps(),
                        sourceWidth = template.canvasWidth,
                        sourceHeight = template.canvasHeight,
                        targetWidth = 220,
                        targetHeight = 220,
                        backgroundColor = AndroidColor.WHITE
                    )
                    bmp.asImageBitmap()
                } else {
                    val url = template.thumbnailUrl ?: template.imageUrl ?: return@withContext null
                    val bytes = communityClient.downloadBytes(url) ?: return@withContext null
                    val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
                }
            }
            if (loaded != null) {
                AndroidTemplateThumbCache.cache.put(template.id, loaded)
                thumb = loaded
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = cs.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White),
                contentAlignment = Alignment.Center
            ) {
                if (thumb != null) {
                    Image(
                        bitmap = thumb!!,
                        contentDescription = template.titleTr,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(4.dp)
                    )
                } else {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                }
                if (isOpening) {
                    Box(
                        modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f)),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), color = Color.White, strokeWidth = 2.5.dp)
                    }
                }
            }
            Text(
                text = template.titleTr,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = cs.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 14.sp
            )
            Text(
                text = if (template.source == TemplateSource.OFFLINE) template.category.labelTr else "${template.license} • ${template.sourceName}",
                fontSize = 10.sp,
                color = cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
