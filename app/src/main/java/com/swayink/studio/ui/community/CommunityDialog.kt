package com.swayink.studio.ui.community

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.asImageBitmap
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
import com.swayink.studio.ui.theme.StudioSurfaceButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

private object AndroidCommunityImageCache {
    private val cache = ConcurrentHashMap<String, ImageBitmap>()
    fun get(url: String): ImageBitmap? = cache[url]
    fun put(url: String, bmp: ImageBitmap) {
        if (cache.size > 48) cache.clear()
        cache[url] = bmp
    }
}

@Composable
fun CommunityDialog(
    settings: SPenSettings,
    onUpdateSettings: (SPenSettings) -> Unit,
    onImportRemix: (ProjectDocument) -> Unit,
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

    fun persistSession(s: CommunitySession) {
        session = s
        onUpdateSettings(
            settings.copy(
                communityAccessToken = s.accessToken,
                communityRefreshToken = s.refreshToken,
                communityUserId = s.userId,
                communityDisplayName = s.displayName.trim().take(32),
                communityEmail = s.email.trim(),
                communityIsAnonymous = s.isAnonymous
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
        if (config.isConfigured) reloadFeed()
    }

    suspend fun ensureSignedIn(): CommunitySession? {
        if (session.isSignedIn) return session
        val authRes = client.signInAnonymously(config, session.displayName)
        val created = authRes.session
        if (created != null) {
            persistSession(created)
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
            shape = RoundedCornerShape(24.dp),
            color = cs.surfaceContainerLow,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxSize(0.9f)
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Outlined.Public, contentDescription = null, tint = cs.primary)
                    Text("Topluluk", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = cs.onSurface, modifier = Modifier.weight(1f))
                    StudioSurfaceButton(
                        onClick = { showAccountDialog = true },
                        icon = Icons.Outlined.AccountCircle,
                        height = 36.dp,
                        contentPaddingHorizontal = 9.dp
                    )
                    StudioSurfaceButton(
                        onClick = { showServerDialog = true },
                        icon = Icons.Outlined.Settings,
                        height = 36.dp,
                        contentPaddingHorizontal = 9.dp
                    )
                    IconButton(onClick = { reloadFeed() }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Yenile")
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Outlined.Close, contentDescription = "Kapat")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StudioSurfaceButton(
                        onClick = { sortMode = CommunitySortMode.NEWEST },
                        selected = sortMode == CommunitySortMode.NEWEST,
                        label = "Yeni",
                        height = 36.dp,
                        contentPaddingHorizontal = 10.dp
                    )
                    StudioSurfaceButton(
                        onClick = { sortMode = CommunitySortMode.POPULAR },
                        selected = sortMode == CommunitySortMode.POPULAR,
                        label = "Popüler",
                        height = 36.dp,
                        contentPaddingHorizontal = 10.dp
                    )
                    StudioSurfaceButton(
                        onClick = {
                            templatesOnly = !templatesOnly
                            reloadFeed()
                        },
                        selected = templatesOnly,
                        label = "Şablon",
                        height = 36.dp,
                        contentPaddingHorizontal = 10.dp
                    )
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Ara...", fontSize = 12.sp) },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { reloadFeed() }) {
                        Icon(Icons.Outlined.Search, contentDescription = "Ara", tint = cs.primary)
                    }
                }

                statusText?.let {
                    Surface(color = cs.surfaceContainerHigh, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(it, fontSize = 12.sp, color = cs.onSurfaceVariant, modifier = Modifier.padding(10.dp))
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        !config.isConfigured -> {
                            Column(
                                modifier = Modifier.align(Alignment.Center).padding(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Outlined.Settings, contentDescription = null, tint = cs.primary, modifier = Modifier.size(40.dp))
                                Text("Topluluk sunucusu henüz bağlanmadı", fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Ücretsiz Supabase projenin Project URL ve Publishable Key bilgilerini girerek başlatabilirsin.",
                                    fontSize = 12.sp,
                                    color = cs.onSurfaceVariant
                                )
                                Button(onClick = { showServerDialog = true }) {
                                    Text("Sunucu Ayarları")
                                }
                            }
                        }

                        isLoading && posts.isEmpty() -> {
                            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                        }

                        posts.isEmpty() -> {
                            Text("Henüz paylaşım yok.", color = cs.onSurfaceVariant, modifier = Modifier.align(Alignment.Center))
                        }

                        else -> {
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(minSize = 190.dp),
                                contentPadding = PaddingValues(vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(posts, key = { it.id }) { post ->
                                    val liked = post.id in likedIds
                                    AndroidCommunityPostCard(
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
                                            val projUrl = post.projectJsonUrl ?: return@AndroidCommunityPostCard
                                            isRemixingId = post.id
                                            scope.launch {
                                                val doc = client.downloadRemixProject(projUrl)
                                                isRemixingId = null
                                                if (doc != null) {
                                                    onDismiss()
                                                    onImportRemix(doc)
                                                } else {
                                                    statusText = "Remix dosyası indirilemedi."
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
        var urlText by remember { mutableStateOf(settings.resolvedCommunitySupabaseUrl()) }
        var keyText by remember { mutableStateOf(settings.resolvedCommunitySupabaseAnonKey()) }
        Dialog(onDismissRequest = { showServerDialog = false }) {
            Surface(shape = RoundedCornerShape(20.dp), color = cs.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Supabase Topluluk Sunucusu", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text(
                        "Sadece Project URL ve anon / publishable key gir. GEMINI_API_KEY sunucuda tutulur.",
                        fontSize = 12.sp,
                        color = cs.onSurfaceVariant
                    )
                    OutlinedTextField(value = urlText, onValueChange = { urlText = it }, label = { Text("Project URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = keyText, onValueChange = { keyText = it }, label = { Text("Publishable Key") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                        TextButton(onClick = { showServerDialog = false }) { Text("İptal") }
                        Spacer(modifier = Modifier.width(6.dp))
                        Button(onClick = {
                            onUpdateSettings(
                                settings.copy(
                                    communitySupabaseUrl = urlText.trim().trimEnd('/'),
                                    communitySupabaseAnonKey = keyText.trim()
                                )
                            )
                            showServerDialog = false
                        }) { Text("Kaydet") }
                    }
                }
            }
        }
    }

    if (showAccountDialog) {
        AndroidCommunityAccountDialog(
            config = config,
            client = client,
            session = session,
            onSessionUpdated = { persistSession(it) },
            onSignedOut = {
                session = CommunitySession(displayName = session.displayName)
                onUpdateSettings(
                    settings.copy(
                        communityAccessToken = "",
                        communityRefreshToken = "",
                        communityUserId = "",
                        communityEmail = "",
                        communityIsAnonymous = true
                    )
                )
            },
            onDismiss = { showAccountDialog = false }
        )
    }

    commentTarget?.let { post ->
        AndroidCommunityCommentsDialog(
            config = config,
            client = client,
            post = post,
            ensureSession = { ensureSignedIn() },
            onCommentAdded = {
                posts = posts.map { if (it.id == post.id) it.copy(commentsCount = it.commentsCount + 1) else it }
            },
            onDismiss = { commentTarget = null }
        )
    }

    reportTarget?.let { post ->
        var reason by remember { mutableStateOf("Uygunsuz çizim veya yazı") }
        Dialog(onDismissRequest = { reportTarget = null }) {
            Surface(shape = RoundedCornerShape(20.dp), color = cs.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Gönderiyi Şikayet Et", fontWeight = FontWeight.Bold)
                    Text("3 şikayet alan gönderi otomatik olarak gizlenir.", fontSize = 12.sp, color = cs.onSurfaceVariant)
                    OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("Sebep") }, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                        TextButton(onClick = { reportTarget = null }) { Text("İptal") }
                        Spacer(modifier = Modifier.width(6.dp))
                        Button(onClick = {
                            scope.launch {
                                val s = ensureSignedIn() ?: return@launch
                                val ok = client.reportPost(config, s, post.id, reason)
                                statusText = if (ok) "Şikayet iletildi." else "Şikayet gönderilemedi."
                                reportTarget = null
                                reloadFeed()
                            }
                        }) { Text("Gönder") }
                    }
                }
            }
        }
    }
}

@Composable
private fun AndroidCommunityPostCard(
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
    var imageBitmap by remember(post.mediaUrl) { mutableStateOf(AndroidCommunityImageCache.get(post.mediaUrl)) }

    LaunchedEffect(post.mediaUrl) {
        if (imageBitmap == null && post.mediaUrl.isNotBlank()) {
            val bytes = client.downloadBytes(post.mediaUrl)
            if (bytes != null) {
                val decoded = withContext(Dispatchers.IO) {
                    runCatching {
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                    }.getOrNull()
                }
                if (decoded != null) {
                    AndroidCommunityImageCache.put(post.mediaUrl, decoded)
                    imageBitmap = decoded
                }
            }
        }
    }

    Surface(shape = RoundedCornerShape(16.dp), color = cs.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.35f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(cs.surfaceContainerHighest),
                contentAlignment = Alignment.Center
            ) {
                val bmp = imageBitmap
                if (bmp != null) {
                    Image(bitmap = bmp, contentDescription = post.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                }
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = cs.surface.copy(alpha = 0.85f),
                    modifier = Modifier.align(Alignment.TopEnd).padding(4.dp)
                ) {
                    Text(post.mediaType.uppercase(), fontSize = 9.sp, fontWeight = FontWeight.Bold, color = cs.primary, modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp))
                }
            }
            Text(post.title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(post.authorName, fontSize = 11.sp, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onToggleLike, modifier = Modifier.size(28.dp)) {
                        Icon(if (isLiked) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder, contentDescription = "Beğen", tint = if (isLiked) cs.error else cs.onSurfaceVariant, modifier = Modifier.size(16.dp))
                    }
                    Text("${post.likesCount}", fontSize = 11.sp)
                    Spacer(modifier = Modifier.width(4.dp))
                    IconButton(onClick = onOpenComments, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = "Yorumlar", tint = cs.onSurfaceVariant, modifier = Modifier.size(16.dp))
                    }
                    Text("${post.commentsCount}", fontSize = 11.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!post.projectJsonUrl.isNullOrBlank()) {
                        TextButton(onClick = onRemix, enabled = !isRemixing, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) {
                            Text(if (isRemixing) "..." else "Remix", fontSize = 11.sp)
                        }
                    }
                    IconButton(onClick = onReport, modifier = Modifier.size(26.dp)) {
                        Icon(Icons.Outlined.Flag, contentDescription = "Şikayet", tint = cs.onSurfaceVariant, modifier = Modifier.size(14.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun AndroidCommunityAccountDialog(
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
        Surface(shape = RoundedCornerShape(20.dp), color = cs.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(18.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Topluluk Hesabı", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, contentDescription = "Kapat") }
                }
                OutlinedTextField(value = nickname, onValueChange = { nickname = it.take(32) }, label = { Text("Takma Ad") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (!session.isSignedIn) {
                    Button(
                        enabled = !busy && config.isConfigured,
                        onClick = {
                            busy = true
                            scope.launch {
                                val res = client.signInAnonymously(config, nickname)
                                busy = false
                                message = res.message
                                res.session?.let(onSessionUpdated)
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Tek Tıkla Anonim Başla") }
                } else {
                    Text(if (session.isAnonymous) "Anonim hesap (e-posta bağlayabilirsin)" else "Giriş: ${session.email}", fontSize = 12.sp, color = cs.primary)
                    OutlinedButton(
                        enabled = !busy,
                        onClick = {
                            busy = true
                            scope.launch {
                                val res = client.updateDisplayName(config, session, nickname)
                                busy = false
                                message = res.message
                                res.session?.let(onSessionUpdated)
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Takma Adı Güncelle") }
                }
                Spacer(modifier = Modifier.height(2.dp))
                OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("E-posta") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("Şifre (6+)") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    if (session.isSignedIn && session.isAnonymous) {
                        Button(
                            enabled = !busy && email.isNotBlank() && password.length >= 6,
                            onClick = {
                                busy = true
                                scope.launch {
                                    val res = client.linkEmailToAnonymousAccount(config, session, email, password)
                                    busy = false
                                    message = res.message
                                    res.session?.let(onSessionUpdated)
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Bağla") }
                    } else {
                        Button(
                            enabled = !busy && email.isNotBlank() && password.length >= 6,
                            onClick = {
                                busy = true
                                scope.launch {
                                    val res = client.signUpWithEmail(config, email, password, nickname)
                                    busy = false
                                    message = res.message
                                    res.session?.let(onSessionUpdated)
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Kayıt Ol") }
                    }
                    OutlinedButton(
                        enabled = !busy && email.isNotBlank() && password.length >= 6,
                        onClick = {
                            busy = true
                            scope.launch {
                                val res = client.signInWithEmail(config, email, password)
                                busy = false
                                message = res.message
                                res.session?.let(onSessionUpdated)
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Giriş") }
                }
                if (session.isSignedIn) {
                    TextButton(onClick = {
                        onSignedOut()
                        message = "Çıkış yapıldı."
                    }) { Text("Çıkış Yap", color = cs.error) }
                }
                message?.let { Text(it, fontSize = 12.sp, color = cs.onSurfaceVariant) }
            }
        }
    }
}

@Composable
private fun AndroidCommunityCommentsDialog(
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
        Surface(shape = RoundedCornerShape(20.dp), color = cs.surfaceContainerHigh, modifier = Modifier.fillMaxWidth().heightIn(min = 320.dp, max = 520.dp)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(post.title, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, contentDescription = "Kapat") }
                }
                LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(comments, key = { it.id }) { c ->
                        Surface(shape = RoundedCornerShape(10.dp), color = cs.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                Text(c.authorName, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = cs.primary)
                                Text(c.body, fontSize = 12.sp)
                            }
                        }
                    }
                }
                status?.let { Text(it, fontSize = 11.sp, color = cs.error) }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = draft, onValueChange = { draft = it.take(400) }, placeholder = { Text("Yorum yaz...") }, singleLine = true, modifier = Modifier.weight(1f))
                    IconButton(
                        enabled = !busy && draft.isNotBlank(),
                        onClick = {
                            if (CommunityTextPreFilter.containsBlockedLanguage(draft)) {
                                status = "Yorumda uygunsuz ifade var."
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
fun PublishCommunityDialog(
    document: ProjectDocument,
    settings: SPenSettings,
    onUpdateSettings: (SPenSettings) -> Unit,
    onExportMedia: suspend (asGif: Boolean, includeProjectJson: Boolean) -> Pair<ByteArray, String?>,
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
        Surface(shape = RoundedCornerShape(22.dp), color = cs.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(18.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.CloudUpload, contentDescription = null, tint = cs.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Toplulukta Paylaş", fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss, enabled = !busy) { Icon(Icons.Outlined.Close, contentDescription = "Kapat") }
                }
                if (!config.isConfigured) {
                    Text("Önce ana menüde Topluluk > Sunucu ayarlarından Supabase bilgilerini gir.", color = cs.error, fontSize = 12.sp)
                }
                OutlinedTextField(value = title, onValueChange = { title = it.take(80) }, label = { Text("Başlık") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = description, onValueChange = { description = it.take(400) }, label = { Text("Açıklama") }, maxLines = 3, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StudioSurfaceButton(onClick = { asGif = false }, selected = !asGif, label = "PNG", height = 36.dp)
                    StudioSurfaceButton(onClick = { asGif = true }, selected = asGif, label = "GIF", height = 36.dp)
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("Remix'e izin ver (.swayink proje)", modifier = Modifier.weight(1f), fontSize = 13.sp)
                    Switch(checked = allowRemix, onCheckedChange = { allowRemix = it })
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Şablon olarak da gönder", fontSize = 13.sp)
                        Text(
                            "Temiz çizgi/boyama çalışmasıysa Şablonlar'a, değilse sadece Topluluk'a eklenir.",
                            fontSize = 10.5.sp,
                            color = cs.onSurfaceVariant
                        )
                    }
                    Switch(checked = submitAsTemplate, onCheckedChange = { submitAsTemplate = it })
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = cs.primary, modifier = Modifier.size(16.dp))
                    Text("Yayın öncesi Gemini AI ile güvenlik kontrolü yapılır.", fontSize = 11.sp, color = cs.onSurfaceVariant)
                }
                statusMessage?.let {
                    Surface(shape = RoundedCornerShape(10.dp), color = if (publishSucceeded) cs.primaryContainer else cs.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (publishSucceeded) Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = cs.onPrimaryContainer)
                            Text(it, fontSize = 12.sp, color = if (publishSucceeded) cs.onPrimaryContainer else cs.onSurface)
                        }
                    }
                }
                Button(
                    enabled = !busy && config.isConfigured && title.isNotBlank(),
                    onClick = {
                        if (CommunityTextPreFilter.containsBlockedLanguage(title) ||
                            CommunityTextPreFilter.containsBlockedLanguage(description)
                        ) {
                            statusMessage = "Başlık veya açıklamada uygunsuz ifade var."
                            return@Button
                        }
                        busy = true
                        publishSucceeded = false
                        statusMessage = "Hazırlanıyor ve Gemini AI güvenlik kontrolünden geçiyor..."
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
                                onUpdateSettings(
                                    settings.copy(
                                        communityAccessToken = created.accessToken,
                                        communityRefreshToken = created.refreshToken,
                                        communityUserId = created.userId,
                                        communityDisplayName = created.displayName,
                                        communityEmail = created.email,
                                        communityIsAnonymous = created.isAnonymous
                                    )
                                )
                            }
                            val (mediaBytes, projJson) = onExportMedia(asGif, allowRemix)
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
                            statusMessage = res.message.ifBlank { if (res.ok) "Paylaşıldı." else "Reddedildi." }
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
