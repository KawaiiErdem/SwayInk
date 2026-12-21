package com.swayink.studio.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.swayink.studio.community.CommunityClient
import com.swayink.studio.community.CommunityConfig
import com.swayink.studio.community.PublicCollabRoom
import com.swayink.studio.core.collab.CollabConnectionMode
import com.swayink.studio.core.collab.CollabRejectReason
import com.swayink.studio.core.collab.CollabRole
import com.swayink.studio.core.collab.CollabSessionSnapshot
import com.swayink.studio.core.collab.DEFAULT_COLLAB_PARTICIPANTS
import com.swayink.studio.core.collab.DEFAULT_COLLAB_PORT
import com.swayink.studio.core.collab.MAX_COLLAB_PARTICIPANTS
import com.swayink.studio.core.collab.MIN_COLLAB_PARTICIPANTS
import com.swayink.studio.core.engine.SPenSettings
import com.swayink.studio.i18n.LocalStrings
import com.swayink.studio.ui.theme.LocalStudioLayout
import com.swayink.studio.ui.theme.LocalStudioSemanticColors
import com.swayink.studio.ui.theme.StudioBadge
import com.swayink.studio.ui.theme.StudioHairlineDivider
import com.swayink.studio.ui.theme.StudioSectionHeader
import com.swayink.studio.ui.theme.StudioSurfaceButton
import com.swayink.studio.ui.theme.TabularLabelStyle
import kotlinx.coroutines.delay
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch

@Composable
fun CollabDialog(
    collabState: CollabSessionSnapshot,
    defaultDisplayName: String,
    defaultRoomName: String,
    onStartInternetHost: (displayName: String, roomName: String, maxParticipants: Int, pin: String, isPublic: Boolean) -> Unit,
    onJoinInternetRoom: (displayName: String, roomCode: String, pin: String) -> Unit,
    onStartLanHost: (displayName: String, roomName: String, maxParticipants: Int, port: Int, pin: String) -> Unit,
    onJoinLanRoom: (displayName: String, hostAddress: String, port: Int, pin: String) -> Unit,
    onUpdateMaxParticipants: (Int) -> Unit,
    onLeaveOrStop: () -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val semantic = LocalStudioSemanticColors.current
    val s = LocalStrings.current
    val layout = LocalStudioLayout.current
    val clipboard = LocalClipboardManager.current

    var connectionMode by remember { mutableStateOf(CollabConnectionMode.INTERNET_RELAY) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var displayName by remember(defaultDisplayName) {
        mutableStateOf(defaultDisplayName.ifBlank { s.collabDefaultGuestName })
    }
    var roomName by remember(defaultRoomName) {
        mutableStateOf(defaultRoomName.ifBlank { "SwayInk Room" })
    }
    var maxParticipants by remember { mutableIntStateOf(DEFAULT_COLLAB_PARTICIPANTS) }
    var hostPortText by remember { mutableStateOf(DEFAULT_COLLAB_PORT.toString()) }
    var hostPin by remember { mutableStateOf("") }
    var hostIsPublic by remember { mutableStateOf(false) }

    var joinRoomCode by remember { mutableStateOf("") }
    var joinAddress by remember { mutableStateOf("") }
    var joinPin by remember { mutableStateOf("") }
    var copiedFeedback by remember { mutableStateOf(false) }
    val roomScope = rememberCoroutineScope()
    val publicClient = remember { CommunityClient() }
    val publicConfig = remember {
        CommunityConfig(SPenSettings.DEFAULT_COMMUNITY_SUPABASE_URL, SPenSettings.DEFAULT_COMMUNITY_SUPABASE_ANON_KEY)
    }
    var publicRooms by remember { mutableStateOf<List<PublicCollabRoom>>(emptyList()) }
    var isLoadingPublicRooms by remember { mutableStateOf(false) }

    fun refreshPublicRooms() {
        if (!publicConfig.isConfigured) return
        isLoadingPublicRooms = true
        roomScope.launch {
            publicRooms = publicClient.fetchPublicCollabRooms(publicConfig)
            isLoadingPublicRooms = false
        }
    }

    LaunchedEffect(connectionMode, selectedTab, collabState.isActive) {
        if (!collabState.isActive && connectionMode == CollabConnectionMode.INTERNET_RELAY && selectedTab == 1) {
            refreshPublicRooms()
        }
    }

    LaunchedEffect(copiedFeedback) {
        if (copiedFeedback) {
            delay(1800L)
            copiedFeedback = false
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 540.dp)
                .heightIn(max = (layout.heightDp * 0.92f).dp)
                .padding(if (layout.isPhone) 12.dp else 20.dp),
            shape = RoundedCornerShape(28.dp),
            color = cs.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .padding(if (layout.isPhone) 16.dp else 22.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = s.collabTitle,
                            color = cs.onSurface,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = s.collabSubtitle,
                            color = cs.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, s.close, tint = cs.onSurfaceVariant)
                    }
                }

                if (collabState.isActive) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = semantic.success.copy(alpha = 0.14f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    if (collabState.connectionMode == CollabConnectionMode.INTERNET_RELAY) {
                                        Icons.Outlined.Public
                                    } else {
                                        Icons.Outlined.Groups
                                    },
                                    null,
                                    tint = semantic.success
                                )
                                Column {
                                    Text(
                                        text = collabState.roomName.ifBlank { s.collabRoomActiveTitle },
                                        color = cs.onSurface,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = s.collabParticipantsFmt(collabState.peers.size, collabState.maxParticipants),
                                        style = TabularLabelStyle.copy(color = semantic.success, fontSize = 12.sp)
                                    )
                                }
                            }
                            if (collabState.pin.isNotBlank()) {
                                StudioBadge(text = "${s.collabPinRequiredTag}: ${collabState.pin}", color = cs.tertiary)
                            }
                        }
                    }

                    if (collabState.connectionMode == CollabConnectionMode.INTERNET_RELAY && collabState.roomCode.isNotBlank()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = s.collabShareRoomCodeHint,
                                color = cs.onSurfaceVariant,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = cs.primaryContainer.copy(alpha = 0.55f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 11.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = collabState.roomCode,
                                        style = TabularLabelStyle.copy(
                                            color = cs.onPrimaryContainer,
                                            fontSize = 20.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 1.4.sp
                                        )
                                    )
                                    StudioSurfaceButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(collabState.roomCode))
                                            copiedFeedback = true
                                        },
                                        icon = Icons.Outlined.ContentCopy,
                                        label = if (copiedFeedback) s.collabCopied else s.collabCopyBtn,
                                        height = 34.dp
                                    )
                                }
                            }
                        }
                    } else if (collabState.role == CollabRole.HOST) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = s.collabShareAddressHint,
                                color = cs.onSurfaceVariant,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                            collabState.hostAddresses.forEach { ip ->
                                val fullAddr = "$ip:${collabState.tcpPort}"
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = cs.surfaceContainerHigh,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 9.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = fullAddr,
                                            style = TabularLabelStyle.copy(
                                                color = cs.onSurface,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        )
                                        StudioSurfaceButton(
                                            onClick = {
                                                clipboard.setText(AnnotatedString(fullAddr))
                                                copiedFeedback = true
                                            },
                                            icon = Icons.Outlined.ContentCopy,
                                            label = if (copiedFeedback) s.collabCopied else s.collabCopyBtn,
                                            height = 32.dp
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (collabState.role == CollabRole.HOST) {
                        StudioSectionHeader(
                            title = s.collabMaxParticipantsLabel,
                            trailing = {
                                Text(
                                    text = "${collabState.maxParticipants}",
                                    style = TabularLabelStyle.copy(color = cs.primary, fontWeight = FontWeight.Bold)
                                )
                            }
                        )
                        ParticipantLimitChips(
                            selected = collabState.maxParticipants,
                            onSelect = onUpdateMaxParticipants
                        )
                    }

                    StudioHairlineDivider()
                    StudioSectionHeader(
                        title = s.collabParticipantsFmt(collabState.peers.size, collabState.maxParticipants)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        collabState.peers.forEach { peer ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = cs.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(12.dp)
                                            .clip(CircleShape)
                                            .background(Color(peer.colorArgb))
                                    )
                                    Text(
                                        text = peer.displayName,
                                        color = cs.onSurface,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (peer.isHost) {
                                        StudioBadge(text = s.collabHostBadge, color = cs.primary)
                                    }
                                }
                            }
                        }
                    }

                    Button(
                        onClick = onLeaveOrStop,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = cs.error,
                            contentColor = cs.onError
                        ),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                    ) {
                        Text(
                            text = if (collabState.role == CollabRole.HOST) s.collabHostStopBtn else s.collabLeaveRoomBtn,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                } else {
                    // Connection Mode Selector: Internet Room Code (Default) vs Local Wi-Fi
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StudioSurfaceButton(
                            onClick = { connectionMode = CollabConnectionMode.INTERNET_RELAY },
                            selected = connectionMode == CollabConnectionMode.INTERNET_RELAY,
                            icon = Icons.Outlined.Public,
                            label = s.collabModeInternet,
                            modifier = Modifier.weight(1f),
                            height = 38.dp
                        )
                        StudioSurfaceButton(
                            onClick = { connectionMode = CollabConnectionMode.LOCAL_LAN },
                            selected = connectionMode == CollabConnectionMode.LOCAL_LAN,
                            icon = Icons.Outlined.Wifi,
                            label = s.collabModeLocalLan,
                            modifier = Modifier.weight(1f),
                            height = 38.dp
                        )
                    }

                    // Host / Join Tabs
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(cs.surfaceContainer)
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(s.collabTabHost, s.collabTabJoin).forEachIndexed { idx, label ->
                            val selected = selectedTab == idx
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) cs.primaryContainer else Color.Transparent)
                                    .clickable { selectedTab = idx }
                                    .padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant,
                                    fontSize = 13.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                )
                            }
                        }
                    }

                    val fieldColors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = cs.primary,
                        unfocusedBorderColor = cs.surfaceContainerHighest,
                        focusedContainerColor = cs.surfaceContainerHigh,
                        unfocusedContainerColor = cs.surfaceContainerHigh,
                        focusedTextColor = cs.onSurface,
                        unfocusedTextColor = cs.onSurface
                    )

                    OutlinedTextField(
                        value = displayName,
                        onValueChange = { displayName = it },
                        label = { Text(s.collabDisplayNameLabel, fontSize = 12.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (selectedTab == 0) {
                        OutlinedTextField(
                            value = roomName,
                            onValueChange = { roomName = it },
                            label = { Text(s.collabRoomNameLabel, fontSize = 12.sp) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )

                        StudioSectionHeader(
                            title = s.collabMaxParticipantsLabel,
                            trailing = {
                                Text(
                                    text = "$maxParticipants",
                                    style = TabularLabelStyle.copy(color = cs.primary, fontWeight = FontWeight.Bold)
                                )
                            }
                        )
                        ParticipantLimitChips(
                            selected = maxParticipants,
                            onSelect = { maxParticipants = it }
                        )

                        if (connectionMode == CollabConnectionMode.INTERNET_RELAY) {
                            OutlinedTextField(
                                value = hostPin,
                                onValueChange = { hostPin = it.take(12) },
                                label = { Text(s.collabPinOptionalLabel, fontSize = 12.sp) },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                colors = fieldColors,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = hostPortText,
                                    onValueChange = { raw -> hostPortText = raw.filter { it.isDigit() }.take(5) },
                                    label = { Text(s.collabPortLabel, fontSize = 12.sp) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = fieldColors,
                                    modifier = Modifier.weight(0.9f)
                                )
                                OutlinedTextField(
                                    value = hostPin,
                                    onValueChange = { hostPin = it.take(12) },
                                    label = { Text(s.collabPinOptionalLabel, fontSize = 12.sp) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = fieldColors,
                                    modifier = Modifier.weight(1.3f)
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = cs.secondaryContainer.copy(alpha = 0.6f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (connectionMode == CollabConnectionMode.INTERNET_RELAY) {
                                    s.collabInternetReadyTip
                                } else {
                                    s.collabInternetTip
                                },
                                color = cs.onSecondaryContainer,
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                                modifier = Modifier.padding(12.dp)
                            )
                        }

                        if (connectionMode == CollabConnectionMode.INTERNET_RELAY && publicConfig.isConfigured) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = cs.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Herkese Açık (Public)", color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                        Text("Açık odalar listesinde görünsün, başkaları katılabilsin.", color = cs.onSurfaceVariant, fontSize = 10.5.sp)
                                    }
                                    Switch(checked = hostIsPublic, onCheckedChange = { hostIsPublic = it })
                                }
                            }
                        }

                        if (collabState.connectionFailed) {
                            CollabErrorBanner(s.collabErrConnectFailed)
                        }

                        Button(
                            onClick = {
                                val cleanName = displayName.trim().ifBlank { s.collabDefaultGuestName }
                                val cleanRoom = roomName.trim().ifBlank { "SwayInk Room" }
                                if (connectionMode == CollabConnectionMode.INTERNET_RELAY) {
                                    onStartInternetHost(cleanName, cleanRoom, maxParticipants, hostPin.trim(), hostIsPublic)
                                } else {
                                    val parsedPort = hostPortText.toIntOrNull()?.coerceIn(1024, 65535)
                                        ?: DEFAULT_COLLAB_PORT
                                    onStartLanHost(cleanName, cleanRoom, maxParticipants, parsedPort, hostPin.trim())
                                }
                            },
                            enabled = !collabState.isConnecting,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = cs.primary,
                                contentColor = cs.onPrimary
                            ),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                        ) {
                            if (collabState.isConnecting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = cs.onPrimary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(s.collabConnecting, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            } else {
                                Text(s.collabHostStartBtn, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    } else {
                        if (connectionMode == CollabConnectionMode.INTERNET_RELAY) {
                            if (publicConfig.isConfigured) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    StudioSectionHeader(title = "Açık Odalar (Public)")
                                    IconButton(onClick = { refreshPublicRooms() }, modifier = Modifier.size(32.dp)) {
                                        Icon(Icons.Outlined.Refresh, "Yenile", tint = cs.primary, modifier = Modifier.size(18.dp))
                                    }
                                }
                                if (isLoadingPublicRooms && publicRooms.isEmpty()) {
                                    Surface(shape = RoundedCornerShape(14.dp), color = cs.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                                        Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                            Text("Açık odalar yükleniyor...", fontSize = 11.5.sp, color = cs.onSurfaceVariant)
                                        }
                                    }
                                } else if (publicRooms.isEmpty()) {
                                    Surface(shape = RoundedCornerShape(14.dp), color = cs.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                                        Text(
                                            "Şu an açık oda yok. 'Oda Aç' sekmesinde Herkese Açık seçeneğiyle ilk odayı sen açabilirsin!",
                                            fontSize = 11.5.sp,
                                            color = cs.onSurfaceVariant,
                                            modifier = Modifier.padding(12.dp)
                                        )
                                    }
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        publicRooms.forEach { room ->
                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
                                                color = cs.surfaceContainerHigh,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .clickable {
                                                        joinRoomCode = room.roomCode
                                                        if (!room.hasPin) {
                                                            val cleanName = displayName.trim().ifBlank { s.collabDefaultGuestName }
                                                            onJoinInternetRoom(cleanName, room.roomCode, "")
                                                        }
                                                    }
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Icon(Icons.Outlined.Public, null, tint = cs.primary, modifier = Modifier.size(18.dp))
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(room.roomName, color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                        Text("${room.hostName} • ${room.roomCode}", style = TabularLabelStyle.copy(fontSize = 10.5.sp), color = cs.onSurfaceVariant, maxLines = 1)
                                                    }
                                                    if (room.hasPin) {
                                                        Icon(Icons.Outlined.Lock, "Şifreli", tint = cs.tertiary, modifier = Modifier.size(15.dp))
                                                    }
                                                    StudioBadge(text = "${room.currentCount}/${room.maxParticipants}", color = cs.primary)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            OutlinedTextField(
                                value = joinRoomCode,
                                onValueChange = { raw -> joinRoomCode = raw.uppercase().take(10) },
                                label = { Text(s.collabRoomCodeLabel, fontSize = 12.sp) },
                                placeholder = { Text(s.collabRoomCodePlaceholder) },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                colors = fieldColors,
                                modifier = Modifier.fillMaxWidth()
                            )

                            OutlinedTextField(
                                value = joinPin,
                                onValueChange = { joinPin = it.take(12) },
                                label = { Text(s.collabPinOptionalLabel, fontSize = 12.sp) },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                colors = fieldColors,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            StudioSectionHeader(title = s.collabNearbyRoomsTitle)
                            if (collabState.discoveredRooms.isEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = cs.surfaceContainerHigh,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = s.collabNoNearbyRooms,
                                        color = cs.onSurfaceVariant,
                                        fontSize = 11.5.sp,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    collabState.discoveredRooms.forEach { room ->
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = cs.surfaceContainerHigh,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(14.dp))
                                                .clickable {
                                                    joinAddress = "${room.hostAddress}:${room.tcpPort}"
                                                }
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Icon(Icons.Outlined.Wifi, null, tint = cs.primary, modifier = Modifier.size(18.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = room.roomName,
                                                        color = cs.onSurface,
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = "${room.hostName} • ${room.hostAddress}:${room.tcpPort}",
                                                        style = TabularLabelStyle.copy(fontSize = 10.5.sp),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                if (room.hasPin) {
                                                    StudioBadge(text = s.collabPinRequiredTag, color = cs.tertiary)
                                                }
                                                StudioBadge(text = "${room.currentCount}/${room.maxParticipants}")
                                            }
                                        }
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = joinAddress,
                                onValueChange = { joinAddress = it },
                                label = { Text(s.collabJoinAddressLabel, fontSize = 12.sp) },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                colors = fieldColors,
                                modifier = Modifier.fillMaxWidth()
                            )

                            OutlinedTextField(
                                value = joinPin,
                                onValueChange = { joinPin = it.take(12) },
                                label = { Text(s.collabPinOptionalLabel, fontSize = 12.sp) },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                colors = fieldColors,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        val errorText = when {
                            collabState.rejectReason == CollabRejectReason.ROOM_FULL -> s.collabErrRoomFull
                            collabState.rejectReason == CollabRejectReason.INVALID_PIN -> s.collabErrInvalidPin
                            collabState.rejectReason == CollabRejectReason.ROOM_NOT_FOUND -> s.collabErrRoomNotFound
                            collabState.connectionFailed || collabState.rejectReason != null -> s.collabErrConnectFailed
                            else -> null
                        }
                        if (errorText != null) {
                            CollabErrorBanner(errorText)
                        }

                        val canJoin = if (connectionMode == CollabConnectionMode.INTERNET_RELAY) {
                            joinRoomCode.isNotBlank()
                        } else {
                            joinAddress.isNotBlank()
                        }

                        Button(
                            onClick = {
                                val cleanName = displayName.trim().ifBlank { s.collabDefaultGuestName }
                                if (connectionMode == CollabConnectionMode.INTERNET_RELAY) {
                                    onJoinInternetRoom(cleanName, joinRoomCode.trim(), joinPin.trim())
                                } else {
                                    val (parsedIp, parsedPort) = parseHostPort(joinAddress)
                                    onJoinLanRoom(cleanName, parsedIp, parsedPort, joinPin.trim())
                                }
                            },
                            enabled = !collabState.isConnecting && canJoin,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = cs.primary,
                                contentColor = cs.onPrimary
                            ),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                        ) {
                            if (collabState.isConnecting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = cs.onPrimary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(s.collabConnecting, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            } else {
                                Text(s.collabJoinBtn, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CollabErrorBanner(errorText: String) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = cs.error.copy(alpha = 0.16f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Outlined.ErrorOutline, null, tint = cs.error, modifier = Modifier.size(18.dp))
            Text(errorText, color = cs.onSurface, fontSize = 12.sp)
        }
    }
}

@Composable
private fun ParticipantLimitChips(
    selected: Int,
    onSelect: (Int) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        (MIN_COLLAB_PARTICIPANTS..MAX_COLLAB_PARTICIPANTS).forEach { count ->
            val isSelected = count == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isSelected) cs.primaryContainer else cs.surfaceContainerHigh)
                    .clickable { onSelect(count) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "$count",
                    color = if (isSelected) cs.onPrimaryContainer else cs.onSurfaceVariant,
                    fontSize = 13.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                )
            }
        }
    }
}

private fun parseHostPort(input: String): Pair<String, Int> {
    val clean = input.trim()
    val lastColon = clean.lastIndexOf(':')
    return if (lastColon > 0 && lastColon < clean.lastIndex) {
        val host = clean.substring(0, lastColon).trim()
        val port = clean.substring(lastColon + 1).trim().toIntOrNull()?.coerceIn(1, 65535)
            ?: DEFAULT_COLLAB_PORT
        host to port
    } else {
        clean to DEFAULT_COLLAB_PORT
    }
}
