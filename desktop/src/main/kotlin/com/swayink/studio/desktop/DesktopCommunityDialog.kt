package com.swayink.studio.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.swayink.studio.community.CommunityClient
import com.swayink.studio.community.CommunityComment
import com.swayink.studio.community.CommunityConfig
import com.swayink.studio.community.CommunityPost
import com.swayink.studio.community.CommunitySession
import com.swayink.studio.community.CommunitySortMode
import com.swayink.studio.community.CommunityTextPreFilter
import com.swayink.studio.core.engine.ProjectDocument
import com.swayink.studio.core.engine.SPenSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Image as SkiaImage
import java.util.concurrent.ConcurrentHashMap

private object DesktopCommunityImageCache {
    private val cache = ConcurrentHashMap<String, ImageBitmap>()
    fun get(url: String): ImageBitmap? = cache[url]
    fun put(url: String, bmp: ImageBitmap) {
        if (cache.size > 60) cache.clear()
        cache[url] = bmp
    }
}

@Composable
fun DesktopCommunityDialog(
    controller: DesktopStudioController,
    settings: SPenSettings,
    onOpenRemixedProject: () -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val client = remember { CommunityClient() }

    val resolvedUrl = settings.resolvedCommunitySupabaseUrl()
    val resolvedAnonKey = settings.resolvedCommunitySupabaseAnonKey()
    val config = remember(resolvedUrl, resolvedAnonKey) {
        CommunityConfig(resolvedUrl, resolvedAnonKey)
    }
    var session by remember(
        settings.communityAccessToken,
        settings.communityUserId,
        settings.communityDisplayName,
        settings.communityEmail,
        settings.communityIsAnonymous
    ) {
        mutableStateOf(
            CommunitySession(
                accessToken = settings.communityAccessToken,
                refreshToken = settings.communityRefreshToken,
                userId = settings.communityUserId,
                displayName = settings.communityDisplayName.ifBlank { settings.collabDisplayName.ifBlank { "Sanatçı" } },
                email = settings.communityEmail,
                isAnonymous = settings.communityIsAnonymous
            )
        )
    }

    var sortMode by remember { mutableStateOf(CommunitySortMode.NEWEST) }
    var templatesOnly by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var posts by remember { mutableStateOf<List<CommunityPost>>(emptyList()) }
    var likedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var isLoading by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }

    var showServerDialog by remember { mutableStateOf(!config.isConfigured) }
    var showAccountDialog by remember { mutableStateOf(false) }
    var commentTarget by remember { mutableStateOf<CommunityPost?>(null) }
    var reportTarget by remember { mutableStateOf<CommunityPost?>(null) }
    var isRemixingId by remember { mutableStateOf<String?>(null) }

    fun reloadFeed() {
        if (!config.isConfigured) {
            posts = emptyList()
            statusText = "Önce Supabase URL ve Publishable Key ayarlarını gir."
            return
        }
        isLoading = true
        statusText = null
        scope.launch {
            val res = client.fetchPosts(
                config = config,
                sortMode = sortMode,
                searchQuery = searchQuery,
                templatesOnly = templatesOnly,
                session = session.takeIf { it.isSignedIn }
            )
            isLoading = false
            if (res.ok) {
                posts = res.posts
                likedIds = res.likedPostIds
            } else {
                statusText = res.message
            }
        }
    }

    LaunchedEffect(config.supabaseUrl, config.anonKey, sortMode) {
        if (config.isConfigured) {
            reloadFeed()
        }
    }

    suspend fun ensureSignedIn(): CommunitySession? {
        if (session.isSignedIn) return session
        val authRes = client.signInAnonymously(config, session.displayName)
        val created = authRes.session
        if (created != null) {
            session = created
            controller.saveCommunitySession(created)
        } else {
            statusText = authRes.message
        }
        return created
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = cs.surfaceContainerLow,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .heightIn(min = 560.dp, max = 820.dp)
                .widthIn(min = 780.dp, max = 1220.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Outlined.Public, contentDescription = null, tint = cs.primary, modifier = Modifier.size(26.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("SwayInk Topluluk", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = cs.onSurface)
                        Text(
                            "Gemini AI moderasyonlu okul/sınıf dostu çizim ve animasyon galerisi",
                            fontSize = 12.sp,
                            color = cs.onSurfaceVariant
                        )
                    }

                    StudioSurfaceButton(
                        onClick = { showAccountDialog = true },
                        icon = Icons.Outlined.AccountCircle,
                        label = if (session.isSignedIn) {
                            "${session.displayName}${if (session.isAnonymous) " (Anonim)" else ""}"
                        } else {
                            "Giriş / Hesap"
                        },
                        height = 38.dp
                    )

                    StudioSurfaceButton(
                        onClick = { showServerDialog = true },
                        icon = Icons.Outlined.Settings,
                        label = "Sunucu",
                        height = 38.dp
                    )

                    IconButton(onClick = { reloadFeed() }) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Yenile", tint = cs.onSurface)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, contentDescription = "Kapat", tint = cs.onSurface)
                    }
                }

                // Filter bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StudioSurfaceButton(
                        onClick = { sortMode = CommunitySortMode.NEWEST },
                        selected = sortMode == CommunitySortMode.NEWEST,
                        label = "En Yeni",
                        height = 38.dp
                    )
                    StudioSurfaceButton(
                        onClick = { sortMode = CommunitySortMode.POPULAR },
                        selected = sortMode == CommunitySortMode.POPULAR,
                        label = "Popüler",
                        height = 38.dp
                    )
                    StudioSurfaceButton(
                        onClick = {
                            templatesOnly = !templatesOnly
                            reloadFeed()
                        },
                        selected = templatesOnly,
                        label = "Şablonlar",
                        height = 38.dp
                    )
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Başlık veya sanatçı ara...", fontSize = 13.sp) },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(onClick = { reloadFeed() }) {
                        Text("Ara")
                    }
                }

                if (!statusText.isNullOrBlank()) {
                    Surface(
                        color = cs.surfaceContainerHigh,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            statusText!!,
                            color = cs.onSurfaceVariant,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                // Content
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        !config.isConfigured -> {
                            Column(
                                modifier = Modifier.align(Alignment.Center),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Outlined.Settings, contentDescription = null, tint = cs.primary, modifier = Modifier.size(44.dp))
                                Text("Topluluk sunucusu henüz bağlanmadı", fontWeight = FontWeight.SemiBold, color = cs.onSurface)
                                Text(
                                    "Ücretsiz Supabase projenin Project URL ve Publishable Key bilgilerini girerek hemen başlatabilirsin.",
                                    color = cs.onSurfaceVariant,
                                    fontSize = 13.sp
                                )
                                Button(onClick = { showServerDialog = true }) {
                                    Text("Sunucu Ayarlarını Aç")
                                }
                            }
                        }

                        isLoading && posts.isEmpty() -> {
                            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                        }

                        posts.isEmpty() -> {
                            Text(
                                "Henüz paylaşım yok. İlk çizimi editörden sen paylaş!",
                                color = cs.onSurfaceVariant,
                                modifier = Modifier.align(Alignment.Center)
                            )
                        }

                        else -> {
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(minSize = 250.dp),
                                contentPadding = PaddingValues(vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(posts, key = { it.id }) { post ->
                                    val liked = post.id in likedIds
                                    DesktopCommunityPostCard(
                                        post = post,
                                        client = client,
                                        isLiked = liked,
                                        isRemixing = isRemixingId == post.id,
                                        onToggleLike = {
                                            scope.launch {
                                                val s = ensureSignedIn() ?: return@launch
                                                val ok = client.toggleLike(config, s, post.id, liked)
                                                if (ok) {
                                                    likedIds = if (liked) likedIds - post.id else likedIds + post.id
                                                    posts = posts.map {
                                                        if (it.id == post.id) {
                                                            it.copy(likesCount = (it.likesCount + if (liked) -1 else 1).coerceAtLeast(0))
                                                        } else {
                                                            it
                                                        }
                                                    }
                                                }
                                            }
                                        },
                                        onOpenComments = { commentTarget = post },
                                        onRemix = {
                                            val projUrl = post.projectJsonUrl ?: return@DesktopCommunityPostCard
                                            isRemixingId = post.id
                                            scope.launch {
                                                val doc = client.downloadRemixProject(projUrl)
                                                isRemixingId = null
                                                if (doc != null) {
                                                    controller.importCommunityRemix(doc) {
                                                        onDismiss()
                                                        onOpenRemixedProject()
                                                    }
                                                } else {
                                                    statusText = "Remix proje dosyası indirilemedi."
                                                }
                                            }
                                        },
                                        onReport = { reportTarget = post }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showServerDialog) {
        DesktopCommunityServerDialog(
            initialUrl = settings.resolvedCommunitySupabaseUrl(),
            initialKey = settings.resolvedCommunitySupabaseAnonKey(),
            onSave = { url, key ->
                controller.saveCommunityConfig(url, key)
                showServerDialog = false
            },
            onDismiss = { showServerDialog = false }
        )
    }

    if (showAccountDialog) {
        DesktopCommunityAccountDialog(
            config = config,
            client = client,
            session = session,
            onSessionUpdated = { updated ->
                session = updated
                controller.saveCommunitySession(updated)
            },
            onSignedOut = {
                session = CommunitySession(displayName = session.displayName)
                controller.clearCommunitySession()
            },
            onDismiss = { showAccountDialog = false }
        )
    }

    commentTarget?.let { post ->
        DesktopCommunityCommentsDialog(
            config = config,
            client = client,
            post = post,
            ensureSession = { ensureSignedIn() },
            onCommentAdded = {
                posts = posts.map {
                    if (it.id == post.id) it.copy(commentsCount = it.commentsCount + 1) else it
                }
            },
            onDismiss = { commentTarget = null }
        )
    }

    reportTarget?.let { post ->
        var reason by remember { mutableStateOf("Uygunsuz çizim veya yazı") }
        Dialog(onDismissRequest = { reportTarget = null }) {
            Surface(shape = RoundedCornerShape(22.dp), color = cs.surfaceContainerHigh, modifier = Modifier.width(400.dp)) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Gönderiyi Şikayet Et", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text("3 farklı şikayet alan gönderi otomatik olarak gizlenir ve incelemeye düşer.", fontSize = 12.sp, color = cs.onSurfaceVariant)
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = { Text("Sebep") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                        TextButton(onClick = { reportTarget = null }) { Text("İptal") }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(onClick = {
                            scope.launch {
                                val s = ensureSignedIn() ?: return@launch
                                val ok = client.reportPost(config, s, post.id, reason)
                                statusText = if (ok) "Şikayet iletildi. Teşekkürler." else "Şikayet gönderilemedi (daha önce şikayet etmiş olabilirsin)."
                                reportTarget = null
                                reloadFeed()
                            }
                        }) {
                            Text("Şikayet Et")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopCommunityPostCard(
    post: CommunityPost,
    client: CommunityClient,
    isLiked: Boolean,
    isRemixing: Boolean,
    onToggleLike: () -> Unit,
    onOpenComments: () -> Unit,
    onRemix: () -> Unit,
    onReport: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    var imageBitmap by remember(post.mediaUrl) { mutableStateOf(DesktopCommunityImageCache.get(post.mediaUrl)) }

    LaunchedEffect(post.mediaUrl) {
        if (imageBitmap == null && post.mediaUrl.isNotBlank()) {
            val bytes = client.downloadBytes(post.mediaUrl)
            if (bytes != null) {
                val decoded = withContext(Dispatchers.IO) {
                    runCatching {
                        val skImg = SkiaImage.makeFromEncoded(bytes)
                        try {
                            Bitmap.makeFromImage(skImg).asComposeImageBitmap()
                        } finally {
                            skImg.close()
                        }
                    }.getOrNull()
                }
                if (decoded != null) {
                    DesktopCommunityImageCache.put(post.mediaUrl, decoded)
                    imageBitmap = decoded
                }
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = cs.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.4f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(cs.surfaceContainerHighest),
                contentAlignment = Alignment.Center
            ) {
                val bmp = imageBitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = post.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = cs.surface.copy(alpha = 0.85f),
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                ) {
                    Text(
                        text = post.mediaType.uppercase(),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = cs.primary,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(post.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(post.authorName, fontSize = 12.sp, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onToggleLike, modifier = Modifier.size(32.dp)) {
                        Icon(
                            if (isLiked) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = "Beğen",
                            tint = if (isLiked) cs.error else cs.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Text("${post.likesCount}", fontSize = 12.sp)
                    Spacer(modifier = Modifier.width(6.dp))
                    IconButton(onClick = onOpenComments, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = "Yorumlar", tint = cs.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                    Text("${post.commentsCount}", fontSize = 12.sp)
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!post.projectJsonUrl.isNullOrBlank()) {
                        TextButton(onClick = onRemix, enabled = !isRemixing, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                            Text(if (isRemixing) "..." else "Remix", fontSize = 12.sp)
                        }
                    }
                    IconButton(onClick = onReport, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Outlined.Flag, contentDescription = "Şikayet Et", tint = cs.onSurfaceVariant, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopCommunityServerDialog(
    initialUrl: String,
    initialKey: String,
    onSave: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    var urlText by remember { mutableStateOf(initialUrl) }
    var keyText by remember { mutableStateOf(initialKey) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(22.dp), color = cs.surfaceContainerHigh, modifier = Modifier.width(480.dp)) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Supabase Topluluk Sunucusu", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(
                    "Sadece Project URL ve anon / publishable key gir. GEMINI_API_KEY sunucuda (Supabase Secrets) tutulur.",
                    fontSize = 12.sp,
                    color = cs.onSurfaceVariant
                )
                OutlinedTextField(
                    value = urlText,
                    onValueChange = { urlText = it },
                    label = { Text("Supabase Project URL") },
                    placeholder = { Text("https://xxxx.supabase.co") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = keyText,
                    onValueChange = { keyText = it },
                    label = { Text("Anon / Publishable Key") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = onDismiss) { Text("İptal") }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(onClick = { onSave(urlText.trim(), keyText.trim()) }) { Text("Kaydet") }
                }
            }
        }
    }
}

@Composable
private fun DesktopCommunityAccountDialog(
    config: CommunityConfig,
    client: CommunityClient,
    session: CommunitySession,
    onSessionUpdated: (CommunitySession) -> Unit,
    onSignedOut: () -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var nickname by remember { mutableStateOf(session.displayName) }
    var email by remember { mutableStateOf(session.email) }
    var password by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(22.dp), color = cs.surfaceContainerHigh, modifier = Modifier.width(440.dp)) {
            Column(
                modifier = Modifier.padding(20.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Topluluk Hesabı", fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, contentDescription = "Kapat") }
                }
                OutlinedTextField(
                    value = nickname,
                    onValueChange = { nickname = it.take(32) },
                    label = { Text("Takma Ad") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (!session.isSignedIn) {
                    Button(
                        onClick = {
                            busy = true
                            scope.launch {
                                val res = client.signInAnonymously(config, nickname)
                                busy = false
                                message = res.message
                                res.session?.let(onSessionUpdated)
                            }
                        },
                        enabled = !busy && config.isConfigured,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Tek Tıkla Anonim Başla")
                    }
                } else {
                    Text(
                        if (session.isAnonymous) "Durum: Anonim hesap (e-posta bağlayabilirsin)" else "Giriş yapıldı: ${session.email}",
                        fontSize = 12.sp,
                        color = cs.primary
                    )
                    OutlinedButton(
                        onClick = {
                            busy = true
                            scope.launch {
                                val res = client.updateDisplayName(config, session, nickname)
                                busy = false
                                message = res.message
                                res.session?.let(onSessionUpdated)
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Takma Adı Güncelle")
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Text("E-posta ile Giriş / Hesap Bağlama", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("E-posta") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Şifre (en az 6 karakter)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    if (session.isSignedIn && session.isAnonymous) {
                        Button(
                            onClick = {
                                busy = true
                                scope.launch {
                                    val res = client.linkEmailToAnonymousAccount(config, session, email, password)
                                    busy = false
                                    message = res.message
                                    res.session?.let(onSessionUpdated)
                                }
                            },
                            enabled = !busy && email.isNotBlank() && password.length >= 6,
                            modifier = Modifier.weight(1f)
                        ) { Text("Hesabı Bağla") }
                    } else {
                        Button(
                            onClick = {
                                busy = true
                                scope.launch {
                                    val res = client.signUpWithEmail(config, email, password, nickname)
                                    busy = false
                                    message = res.message
                                    res.session?.let(onSessionUpdated)
                                }
                            },
                            enabled = !busy && email.isNotBlank() && password.length >= 6,
                            modifier = Modifier.weight(1f)
                        ) { Text("Kayıt Ol") }
                    }
                    OutlinedButton(
                        onClick = {
                            busy = true
                            scope.launch {
                                val res = client.signInWithEmail(config, email, password)
                                busy = false
                                message = res.message
                                res.session?.let(onSessionUpdated)
                            }
                        },
                        enabled = !busy && email.isNotBlank() && password.length >= 6,
                        modifier = Modifier.weight(1f)
                    ) { Text("Giriş Yap") }
                }

                if (session.isSignedIn) {
                    TextButton(onClick = {
                        onSignedOut()
                        message = "Çıkış yapıldı."
                    }) { Text("Çıkış Yap", color = cs.error) }
                }

                message?.let {
                    Text(it, fontSize = 12.sp, color = cs.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun DesktopCommunityCommentsDialog(
    config: CommunityConfig,
    client: CommunityClient,
    post: CommunityPost,
    ensureSession: suspend () -> CommunitySession?,
    onCommentAdded: () -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var comments by remember { mutableStateOf<List<CommunityComment>>(emptyList()) }
    var draft by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(post.id) {
        comments = client.fetchComments(config, post.id)
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(22.dp), color = cs.surfaceContainerHigh, modifier = Modifier.width(480.dp).heightIn(min = 380.dp, max = 600.dp)) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${post.title} — Yorumlar", fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, contentDescription = "Kapat") }
                }
                LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(comments, key = { it.id }) { c ->
                        Surface(shape = RoundedCornerShape(12.dp), color = cs.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(c.authorName, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = cs.primary)
                                Text(c.body, fontSize = 13.sp, color = cs.onSurface)
                            }
                        }
                    }
                }
                status?.let { Text(it, fontSize = 12.sp, color = cs.error) }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it.take(400) },
                        placeholder = { Text("Yorum yaz (AI moderasyonlu)...") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        enabled = !busy && draft.isNotBlank(),
                        onClick = {
                            if (CommunityTextPreFilter.containsBlockedLanguage(draft)) {
                                status = "Yorumda uygunsuz ifade tespit edildi."
                                return@IconButton
                            }
                            busy = true
                            status = null
                            scope.launch {
                                val s = ensureSession()
                                if (s == null) {
                                    busy = false
                                    return@launch
                                }
                                val res = client.postComment(config, s, post.id, s.displayName, draft)
                                busy = false
                                if (res.ok) {
                                    draft = ""
                                    if (!res.hidden && res.comment != null) {
                                        comments = comments + res.comment!!
                                        onCommentAdded()
                                    } else {
                                        status = res.message
                                    }
                                } else {
                                    status = res.message
                                }
                            }
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = "Gönder", tint = cs.primary)
                    }
                }
            }
        }
    }
}

@Composable
fun DesktopPublishCommunityDialog(
    controller: DesktopStudioController,
    document: ProjectDocument,
    settings: SPenSettings,
    currentTimeSec: Float,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val client = remember { CommunityClient() }
    val resolvedUrl = settings.resolvedCommunitySupabaseUrl()
    val resolvedAnonKey = settings.resolvedCommunitySupabaseAnonKey()
    val config = remember(resolvedUrl, resolvedAnonKey) {
        CommunityConfig(resolvedUrl, resolvedAnonKey)
    }

    var title by remember { mutableStateOf(document.name.take(80)) }
    var description by remember { mutableStateOf("") }
    var asGif by remember { mutableStateOf(false) }
    var allowRemix by remember { mutableStateOf(true) }
    var submitAsTemplate by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var publishSucceeded by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = { if (!busy) onDismiss() }) {
        Surface(shape = RoundedCornerShape(24.dp), color = cs.surfaceContainerHigh, modifier = Modifier.width(480.dp)) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.CloudUpload, contentDescription = null, tint = cs.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Toplulukta Paylaş", fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss, enabled = !busy) { Icon(Icons.Outlined.Close, contentDescription = "Kapat") }
                }

                if (!config.isConfigured) {
                    Text(
                        "Önce ana ekrandaki Topluluk > Sunucu penceresinden Supabase Project URL ve Publishable Key bilgilerini gir.",
                        color = cs.error,
                        fontSize = 13.sp
                    )
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(80) },
                    label = { Text("Başlık") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it.take(400) },
                    label = { Text("Açıklama (isteğe bağlı)") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StudioSurfaceButton(onClick = { asGif = false }, selected = !asGif, label = "PNG Çizim", height = 38.dp)
                    StudioSurfaceButton(onClick = { asGif = true }, selected = asGif, label = "GIF Animasyon", height = 38.dp)
                }

                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("Düzenle / Remix'e izin ver (.swayink proje)", modifier = Modifier.weight(1f), fontSize = 13.sp)
                    Switch(checked = allowRemix, onCheckedChange = { allowRemix = it })
                }

                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Şablon olarak da gönder", fontSize = 13.sp)
                        Text(
                            "Gemini AI, çizimin temiz boyama/eskiz şablonu olup olmadığını kontrol eder; değilse sadece Topluluk akışına alır.",
                            fontSize = 11.sp,
                            color = cs.onSurfaceVariant
                        )
                    }
                    Switch(checked = submitAsTemplate, onCheckedChange = { submitAsTemplate = it })
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = cs.primary, modifier = Modifier.size(16.dp))
                    Text("Paylaşım öncesi Gemini AI ile uygunsuz çizim/yazı kontrolü yapılır.", fontSize = 11.sp, color = cs.onSurfaceVariant)
                }

                statusMessage?.let {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (publishSucceeded) cs.primaryContainer else cs.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (publishSucceeded) {
                                Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = cs.onPrimaryContainer)
                            }
                            Text(
                                it,
                                fontSize = 12.sp,
                                color = if (publishSucceeded) cs.onPrimaryContainer else cs.onSurface
                            )
                        }
                    }
                }

                Button(
                    enabled = !busy && config.isConfigured && title.isNotBlank(),
                    onClick = {
                        if (CommunityTextPreFilter.containsBlockedLanguage(title) ||
                            CommunityTextPreFilter.containsBlockedLanguage(description)
                        ) {
                            statusMessage = "Başlık veya açıklamada uygunsuz ifade tespit edildi."
                            return@Button
                        }
                        busy = true
                        publishSucceeded = false
                        statusMessage = "Görsel hazırlanıyor ve Gemini AI güvenlik kontrolünden geçiyor..."
                        scope.launch {
                            var session = CommunitySession(
                                accessToken = settings.communityAccessToken,
                                refreshToken = settings.communityRefreshToken,
                                userId = settings.communityUserId,
                                displayName = settings.communityDisplayName.ifBlank { settings.collabDisplayName.ifBlank { "Sanatçı" } },
                                email = settings.communityEmail,
                                isAnonymous = settings.communityIsAnonymous
                            )
                            if (!session.isSignedIn) {
                                val auth = client.signInAnonymously(config, session.displayName)
                                val created = auth.session
                                if (created == null) {
                                    busy = false
                                    statusMessage = auth.message
                                    return@launch
                                }
                                session = created
                                controller.saveCommunitySession(created)
                            }

                            val (mediaBytes, projJson) = controller.exportBytesForCommunity(
                                document = document,
                                asGif = asGif,
                                timeSec = currentTimeSec,
                                includeProjectJson = allowRemix
                            )
                            if (mediaBytes.isEmpty()) {
                                busy = false
                                statusMessage = "Görsel oluşturulamadı."
                                return@launch
                            }
                            val res = client.publishPost(
                                config = config,
                                session = session,
                                title = title,
                                description = description,
                                authorName = session.displayName,
                                mediaType = if (asGif) "gif" else "png",
                                mediaBytes = mediaBytes,
                                projectJsonString = projJson,
                                width = document.canvasWidth,
                                height = document.canvasHeight,
                                submitAsTemplate = submitAsTemplate
                            )
                            busy = false
                            publishSucceeded = res.ok
                            statusMessage = res.message.ifBlank {
                                if (res.ok) "Paylaşım tamamlandı." else "Paylaşım reddedildi."
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (busy) "Kontrol Ediliyor..." else "Kontrol Et ve Paylaş")
                }
            }
        }
    }
}
