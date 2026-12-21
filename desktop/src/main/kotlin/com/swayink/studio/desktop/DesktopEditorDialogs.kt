package com.swayink.studio.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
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
import com.swayink.studio.core.engine.ProjectDocument
import com.swayink.studio.core.engine.SPenSettings
import com.swayink.studio.export.ExportConfig
import com.swayink.studio.export.ExportFormat
import com.swayink.studio.export.resolveExportDimensions
import com.swayink.studio.i18n.LocalStrings
import kotlin.math.roundToInt

@Composable
fun DesktopCollabDialog(
    collabState: CollabSessionSnapshot,
    defaultDisplayName: String,
    onStartLanDiscovery: () -> Unit,
    onStopLanDiscovery: () -> Unit,
    onHostInternetRoom: (displayName: String, maxParticipants: Int, pin: String, isPublic: Boolean) -> Unit,
    onJoinInternetRoom: (roomCode: String, displayName: String, pin: String) -> Unit,
    onHostLanRoom: (displayName: String, maxParticipants: Int, pin: String) -> Unit,
    onJoinLanRoom: (hostAddress: String, port: Int, displayName: String, pin: String) -> Unit,
    onUpdateMaxParticipants: (Int) -> Unit,
    onLeaveRoom: () -> Unit,
    onClearError: () -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val s = LocalStrings.current
    val csCollab = s.collab
    val clipboard = LocalClipboardManager.current

    DisposableEffect(Unit) {
        onStartLanDiscovery()
        onDispose { onStopLanDiscovery() }
    }

    var connectionMode by remember { mutableStateOf(CollabConnectionMode.INTERNET_RELAY) }
    var selectedTab by remember { mutableStateOf(0) }
    var displayName by remember {
        mutableStateOf(defaultDisplayName.ifBlank { csCollab.defaultGuestName })
    }
    var hostMaxParticipants by remember(collabState.maxParticipants) {
        mutableStateOf(
            if (collabState.isActive) collabState.maxParticipants else DEFAULT_COLLAB_PARTICIPANTS
        )
    }
    var hostPin by remember { mutableStateOf("") }
    var hostIsPublic by remember { mutableStateOf(false) }
    var joinRoomCode by remember { mutableStateOf("") }
    var joinAddress by remember { mutableStateOf("192.168.1.") }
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

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 540.dp)
                .heightIn(max = 760.dp)
                .padding(20.dp),
            shape = RoundedCornerShape(28.dp),
            color = cs.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .padding(22.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(cs.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                if (collabState.isActive && collabState.connectionMode == CollabConnectionMode.INTERNET_RELAY) {
                                    Icons.Outlined.Public
                                } else {
                                    Icons.Outlined.Groups
                                },
                                contentDescription = null,
                                tint = cs.onPrimaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column {
                            Text(
                                text = csCollab.title,
                                color = cs.onSurface,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = csCollab.subtitle,
                                color = cs.onSurfaceVariant,
                                fontSize = 12.sp
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, contentDescription = s.close, tint = cs.onSurfaceVariant)
                    }
                }

                if (collabState.isActive) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = cs.primaryContainer.copy(alpha = 0.45f)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${csCollab.roomActiveTitle} (${collabState.roomName})",
                                    color = cs.onSurface,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                StudioBadge(
                                    text = csCollab.participantsFmt(collabState.peers.size, collabState.maxParticipants),
                                    color = cs.primary
                                )
                            }

                            if (collabState.connectionMode == CollabConnectionMode.INTERNET_RELAY && collabState.roomCode.isNotBlank()) {
                                Text(
                                    text = csCollab.shareRoomCodeHint,
                                    color = cs.onSurfaceVariant,
                                    fontSize = 11.sp
                                )
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = cs.surfaceContainerHigh
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = collabState.roomCode,
                                            color = cs.primary,
                                            fontSize = 20.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 1.4.sp
                                        )
                                        StudioSurfaceButton(
                                            onClick = {
                                                clipboard.setText(AnnotatedString(collabState.roomCode))
                                                copiedFeedback = true
                                            },
                                            icon = Icons.Outlined.ContentCopy,
                                            label = if (copiedFeedback) csCollab.copied else csCollab.copyBtn,
                                            height = 34.dp
                                        )
                                    }
                                }
                            } else if (collabState.role == CollabRole.HOST) {
                                val primaryIp = collabState.hostAddresses.firstOrNull() ?: "127.0.0.1"
                                val shareAddr = "$primaryIp:${collabState.tcpPort}"
                                Text(
                                    text = csCollab.shareAddressHint,
                                    color = cs.onSurfaceVariant,
                                    fontSize = 11.sp
                                )
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = cs.surfaceContainerHigh
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = shareAddr,
                                            color = cs.onSurface,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        StudioSurfaceButton(
                                            onClick = {
                                                clipboard.setText(AnnotatedString(shareAddr))
                                                copiedFeedback = true
                                            },
                                            icon = Icons.Outlined.ContentCopy,
                                            label = if (copiedFeedback) csCollab.copied else csCollab.copyBtn,
                                            height = 32.dp
                                        )
                                    }
                                }
                            }

                            if (collabState.role == CollabRole.HOST) {
                                Text(
                                    text = csCollab.maxParticipantsLabel,
                                    color = cs.onSurfaceVariant,
                                    fontSize = 12.sp
                                )
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    for (cap in MIN_COLLAB_PARTICIPANTS..MAX_COLLAB_PARTICIPANTS) {
                                        StudioSurfaceButton(
                                            onClick = { onUpdateMaxParticipants(cap) },
                                            selected = collabState.maxParticipants == cap,
                                            label = "$cap",
                                            height = 32.dp,
                                            contentPaddingHorizontal = 11.dp
                                        )
                                    }
                                }
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                for (peer in collabState.peers) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = cs.surfaceContainerHigh
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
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
                                                    fontWeight = FontWeight.Medium
                                                )
                                            }
                                            if (peer.isHost) {
                                                StudioBadge(text = csCollab.hostBadge, color = cs.primary)
                                            }
                                        }
                                    }
                                }
                            }

                            Button(
                                onClick = onLeaveRoom,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = cs.error,
                                    contentColor = cs.onError
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    if (collabState.role == CollabRole.HOST) csCollab.hostStopBtn else csCollab.leaveRoomBtn
                                )
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StudioSurfaceButton(
                            onClick = {
                                connectionMode = CollabConnectionMode.INTERNET_RELAY
                                onClearError()
                            },
                            selected = connectionMode == CollabConnectionMode.INTERNET_RELAY,
                            icon = Icons.Outlined.Public,
                            label = csCollab.modeInternet,
                            modifier = Modifier.weight(1f)
                        )
                        StudioSurfaceButton(
                            onClick = {
                                connectionMode = CollabConnectionMode.LOCAL_LAN
                                onClearError()
                            },
                            selected = connectionMode == CollabConnectionMode.LOCAL_LAN,
                            icon = Icons.Outlined.Wifi,
                            label = csCollab.modeLocalLan,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StudioSurfaceButton(
                            onClick = {
                                selectedTab = 0
                                onClearError()
                            },
                            selected = selectedTab == 0,
                            label = csCollab.tabHost,
                            modifier = Modifier.weight(1f)
                        )
                        StudioSurfaceButton(
                            onClick = {
                                selectedTab = 1
                                onClearError()
                            },
                            selected = selectedTab == 1,
                            label = csCollab.tabJoin,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    OutlinedTextField(
                        value = displayName,
                        onValueChange = { displayName = it.take(24) },
                        label = { Text(csCollab.displayNameLabel) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (selectedTab == 0) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = csCollab.maxParticipantsLabel,
                                color = cs.onSurfaceVariant,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                for (cap in MIN_COLLAB_PARTICIPANTS..MAX_COLLAB_PARTICIPANTS) {
                                    StudioSurfaceButton(
                                        onClick = { hostMaxParticipants = cap },
                                        selected = hostMaxParticipants == cap,
                                        label = "$cap",
                                        height = 34.dp,
                                        contentPaddingHorizontal = 12.dp
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = hostPin,
                            onValueChange = { hostPin = it.take(12) },
                            label = { Text(csCollab.pinOptionalLabel) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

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
                                        Text("Açık odalar listesinde görünsün, herkes katılabilsin.", color = cs.onSurfaceVariant, fontSize = 11.sp)
                                    }
                                    Switch(checked = hostIsPublic, onCheckedChange = { hostIsPublic = it })
                                }
                            }
                        }

                        Text(
                            text = if (connectionMode == CollabConnectionMode.INTERNET_RELAY) {
                                csCollab.internetReadyTip
                            } else {
                                csCollab.internetTip
                            },
                            color = cs.onSurfaceVariant,
                            fontSize = 11.sp,
                            lineHeight = 15.sp
                        )

                        if (collabState.connectionFailed) {
                            Text(
                                text = csCollab.errConnectFailed,
                                color = cs.error,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        Button(
                            onClick = {
                                if (connectionMode == CollabConnectionMode.INTERNET_RELAY) {
                                    onHostInternetRoom(displayName, hostMaxParticipants, hostPin, hostIsPublic)
                                } else {
                                    onHostLanRoom(displayName, hostMaxParticipants, hostPin)
                                }
                            },
                            enabled = !collabState.isConnecting,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (collabState.isConnecting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = cs.onPrimary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(csCollab.connecting)
                            } else {
                                Text(csCollab.hostStartBtn)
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
                                            Text("Açık odalar yükleniyor...", fontSize = 12.sp, color = cs.onSurfaceVariant)
                                        }
                                    }
                                } else if (publicRooms.isEmpty()) {
                                    Surface(shape = RoundedCornerShape(14.dp), color = cs.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                                        Text(
                                            "Şu an açık oda yok. 'Oda Aç' sekmesinde Herkese Açık seçeneğiyle ilk odayı sen açabilirsin!",
                                            fontSize = 12.sp,
                                            color = cs.onSurfaceVariant,
                                            modifier = Modifier.padding(12.dp)
                                        )
                                    }
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        for (room in publicRooms) {
                                            Surface(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .clickable {
                                                        joinRoomCode = room.roomCode
                                                        onClearError()
                                                        if (!room.hasPin) {
                                                            onJoinInternetRoom(room.roomCode, displayName, "")
                                                        }
                                                    },
                                                shape = RoundedCornerShape(14.dp),
                                                color = cs.surfaceContainerHigh
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(room.roomName, color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                                        Text("${room.hostName} • ${room.roomCode}", color = cs.onSurfaceVariant, fontSize = 11.sp)
                                                    }
                                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                                        if (room.hasPin) {
                                                            Icon(Icons.Outlined.Lock, csCollab.pinRequiredTag, tint = cs.tertiary, modifier = Modifier.size(15.dp))
                                                        }
                                                        StudioBadge(text = csCollab.participantsFmt(room.currentCount, room.maxParticipants), color = cs.primary)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            OutlinedTextField(
                                value = joinRoomCode,
                                onValueChange = { raw ->
                                    joinRoomCode = raw.uppercase().take(10)
                                    onClearError()
                                },
                                label = { Text(csCollab.roomCodeLabel) },
                                placeholder = { Text(csCollab.roomCodePlaceholder) },
                                leadingIcon = { Icon(Icons.Outlined.Public, contentDescription = null) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            OutlinedTextField(
                                value = joinPin,
                                onValueChange = {
                                    joinPin = it.take(12)
                                    onClearError()
                                },
                                label = { Text(csCollab.pinOptionalLabel) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            StudioSectionHeader(title = csCollab.nearbyRoomsTitle)
                            if (collabState.discoveredRooms.isEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = cs.surfaceContainerHigh,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            Icons.Outlined.Lan,
                                            contentDescription = null,
                                            tint = cs.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = csCollab.noNearbyRooms,
                                            color = cs.onSurfaceVariant,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    for (room in collabState.discoveredRooms) {
                                        Surface(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(14.dp))
                                                .clickable {
                                                    onJoinLanRoom(room.hostAddress, room.tcpPort, displayName, joinPin)
                                                },
                                            shape = RoundedCornerShape(14.dp),
                                            color = cs.surfaceContainerHigh
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = room.roomName,
                                                        color = cs.onSurface,
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                    Text(
                                                        text = "${room.hostName} • ${room.hostAddress}:${room.tcpPort}",
                                                        color = cs.onSurfaceVariant,
                                                        fontSize = 11.sp
                                                    )
                                                }
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    if (room.hasPin) {
                                                        Icon(
                                                            Icons.Outlined.Lock,
                                                            contentDescription = csCollab.pinRequiredTag,
                                                            tint = cs.tertiary,
                                                            modifier = Modifier.size(15.dp)
                                                        )
                                                    }
                                                    StudioBadge(
                                                        text = csCollab.participantsFmt(room.currentCount, room.maxParticipants),
                                                        color = cs.primary
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = joinAddress,
                                onValueChange = {
                                    joinAddress = it
                                    onClearError()
                                },
                                label = { Text(csCollab.joinAddressLabel) },
                                leadingIcon = { Icon(Icons.Outlined.Link, contentDescription = null) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            OutlinedTextField(
                                value = joinPin,
                                onValueChange = {
                                    joinPin = it.take(12)
                                    onClearError()
                                },
                                label = { Text(csCollab.pinOptionalLabel) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        val errorText = when {
                            collabState.rejectReason == CollabRejectReason.ROOM_FULL -> csCollab.errRoomFull
                            collabState.rejectReason == CollabRejectReason.INVALID_PIN -> csCollab.errInvalidPin
                            collabState.rejectReason == CollabRejectReason.ROOM_NOT_FOUND -> csCollab.errRoomNotFound
                            collabState.connectionFailed -> csCollab.errConnectFailed
                            else -> null
                        }
                        if (errorText != null) {
                            Text(
                                text = errorText,
                                color = cs.error,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        val canJoin = if (connectionMode == CollabConnectionMode.INTERNET_RELAY) {
                            joinRoomCode.isNotBlank()
                        } else {
                            joinAddress.isNotBlank()
                        }

                        Button(
                            onClick = {
                                if (connectionMode == CollabConnectionMode.INTERNET_RELAY) {
                                    onJoinInternetRoom(joinRoomCode.trim(), displayName, joinPin)
                                } else {
                                    val raw = joinAddress.trim()
                                    val parts = raw.split(":")
                                    val host = parts.getOrNull(0)?.trim().orEmpty()
                                    val port = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: DEFAULT_COLLAB_PORT
                                    if (host.isNotBlank()) {
                                        onJoinLanRoom(host, port, displayName, joinPin)
                                    }
                                }
                            },
                            enabled = !collabState.isConnecting && canJoin,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (collabState.isConnecting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = cs.onPrimary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(csCollab.connecting)
                            } else {
                                Text(csCollab.joinBtn)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DesktopExportDialog(
    document: ProjectDocument,
    exportState: DesktopExportState,
    onRequestExport: (ExportConfig) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val s = LocalStrings.current

    var format by remember { mutableStateOf(ExportFormat.GIF) }
    var scalePercent by remember { mutableStateOf(100) }
    var fps by remember { mutableStateOf(document.playbackFps.coerceIn(10, 24)) }
    var includeTransparency by remember { mutableStateOf(document.transparentBackground) }

    val scaleOptions = listOf(50, 75, 100, 150)
    val previewConfig = ExportConfig(
        format = format,
        scalePercent = scalePercent,
        fps = fps,
        includeTransparency = includeTransparency
    )
    val (outW, outH) = resolveExportDimensions(document.canvasWidth, document.canvasHeight, previewConfig)

    Dialog(
        onDismissRequest = {
            if (exportState !is DesktopExportState.Running) {
                onReset()
                onDismiss()
            }
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 500.dp)
                .padding(20.dp),
            shape = RoundedCornerShape(28.dp),
            color = cs.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .padding(22.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = s.exportTitle,
                            color = cs.onSurface,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = s.exportSubtitle(document.name),
                            color = cs.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    }
                    IconButton(
                        onClick = {
                            if (exportState !is DesktopExportState.Running) {
                                onReset()
                                onDismiss()
                            }
                        }
                    ) {
                        Icon(Icons.Outlined.Close, contentDescription = s.close, tint = cs.onSurfaceVariant)
                    }
                }

                Text(s.exportFormatLabel, color = cs.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val formats = listOf(
                        ExportFormat.GIF to s.exportGif,
                        ExportFormat.PNG to s.exportPng,
                        ExportFormat.JPG to s.exportJpg
                    )
                    for ((fmt, label) in formats) {
                        StudioSurfaceButton(
                            onClick = { format = fmt },
                            selected = format == fmt,
                            label = label,
                            modifier = Modifier.weight(1f),
                            height = 38.dp
                        )
                    }
                }

                Text(
                    text = s.resolutionLabel(outW, outH),
                    color = cs.onSurfaceVariant,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (pct in scaleOptions) {
                        StudioSurfaceButton(
                            onClick = { scalePercent = pct },
                            selected = scalePercent == pct,
                            label = "%$pct",
                            modifier = Modifier.weight(1f),
                            height = 34.dp
                        )
                    }
                }

                if (format == ExportFormat.GIF) {
                    StudioSliderRow(
                        label = s.fpsLabel,
                        valueText = "$fps FPS",
                        value = fps.toFloat(),
                        valueRange = 8f..24f,
                        onValueChange = { fps = it.roundToInt() }
                    )
                }

                if (format == ExportFormat.GIF || format == ExportFormat.PNG) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = cs.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { includeTransparency = !includeTransparency }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(s.keepTransparencyLabel, color = cs.onSurface, fontSize = 13.sp)
                            Switch(checked = includeTransparency, onCheckedChange = { includeTransparency = it })
                        }
                    }
                }

                when (exportState) {
                    is DesktopExportState.Running -> {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            LinearProgressIndicator(
                                progress = { exportState.progress.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(exportState.statusText, color = cs.onSurfaceVariant, fontSize = 12.sp)
                        }
                    }
                    is DesktopExportState.Completed -> {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = cs.primaryContainer
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = cs.onPrimaryContainer)
                                Column {
                                    Text(s.fileReady, color = cs.onPrimaryContainer, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        exportState.outputFile.absolutePath,
                                        color = cs.onPrimaryContainer.copy(alpha = 0.85f),
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }
                    is DesktopExportState.Failed -> {
                        Text(exportState.message, color = cs.error, fontSize = 12.sp)
                    }
                    DesktopExportState.Idle -> Unit
                }

                Button(
                    onClick = { onRequestExport(previewConfig) },
                    enabled = exportState !is DesktopExportState.Running,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (exportState is DesktopExportState.Running) s.processingBtn else s.exportAndSaveBtn)
                }
            }
        }
    }
}

@Composable
fun DesktopUpdateDialog(
    currentVersion: String,
    repoSlug: String,
    updateState: DesktopUpdateState,
    onSaveRepoSlug: (String) -> Unit,
    onCheckNow: () -> Unit,
    onDownloadAndApply: () -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val s = LocalStrings.current
    var repoText by remember(repoSlug) { mutableStateOf(repoSlug) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = cs.surfaceContainerHigh,
            tonalElevation = 8.dp,
            modifier = Modifier
                .widthIn(min = 420.dp, max = 540.dp)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.SystemUpdate, contentDescription = null, tint = cs.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(s.updateTitle, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Text(
                            s.currentVersionFmt(currentVersion),
                            color = cs.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, contentDescription = s.close)
                    }
                }

                OutlinedTextField(
                    value = repoText,
                    onValueChange = { repoText = it },
                    label = { Text(s.githubRepoLabel) },
                    placeholder = { Text(s.githubRepoHint) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = {
                        onSaveRepoSlug(repoText.trim())
                        onCheckNow()
                    },
                    enabled = updateState !is DesktopUpdateState.Checking &&
                        updateState !is DesktopUpdateState.Downloading,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (updateState is DesktopUpdateState.Checking) {
                            s.checkingUpdate
                        } else {
                            s.checkUpdateBtn
                        }
                    )
                }

                when (updateState) {
                    DesktopUpdateState.Idle -> Unit
                    DesktopUpdateState.Checking -> {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    DesktopUpdateState.RepoNotConfigured -> {
                        Text(s.updateRepoMissingMsg, color = cs.error, fontSize = 12.sp)
                    }
                    DesktopUpdateState.UpToDate -> {
                        Surface(
                            color = cs.primaryContainer,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = cs.onPrimaryContainer)
                                Text(s.upToDateMsg, color = cs.onPrimaryContainer, fontSize = 13.sp)
                            }
                        }
                    }
                    is DesktopUpdateState.Available -> {
                        Surface(
                            color = cs.surfaceContainer,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    s.newVersionFoundFmt(updateState.tagName),
                                    fontWeight = FontWeight.Bold,
                                    color = cs.primary,
                                    fontSize = 14.sp
                                )
                                if (updateState.changelog.isNotBlank()) {
                                    Text(
                                        updateState.changelog,
                                        fontSize = 12.sp,
                                        color = cs.onSurfaceVariant,
                                        modifier = Modifier.heightIn(max = 180.dp)
                                    )
                                }
                                if (!updateState.downloadUrl.isNullOrBlank()) {
                                    Button(
                                        onClick = onDownloadAndApply,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(s.downloadInstallBtn)
                                    }
                                }
                                OutlinedButton(
                                    onClick = { DesktopUpdater.openUrl(updateState.htmlUrl) },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(s.openReleasePageBtn)
                                }
                            }
                        }
                    }
                    is DesktopUpdateState.Downloading -> {
                        val pct = (updateState.progress * 100f).toInt().coerceIn(0, 100)
                        val dlMb = String.format("%.1f", updateState.downloadedBytes / (1024f * 1024f))
                        val totalMb = if (updateState.totalBytes > 0L) {
                            String.format("%.1f", updateState.totalBytes / (1024f * 1024f))
                        } else {
                            "?"
                        }
                        LinearProgressIndicator(
                            progress = { updateState.progress },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            s.downloadingProgressFmt(pct, dlMb, totalMb),
                            fontSize = 12.sp,
                            color = cs.onSurfaceVariant
                        )
                    }
                    is DesktopUpdateState.Applied -> {
                        Surface(
                            color = cs.primaryContainer,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    s.desktopUpdateAppliedHint,
                                    color = cs.onPrimaryContainer,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                val exe = updateState.restartExecutable
                                if (exe != null) {
                                    Button(
                                        onClick = { DesktopUpdater.launchAndExit(exe) },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(s.installNowBtn)
                                    }
                                }
                            }
                        }
                    }
                    is DesktopUpdateState.Downloaded -> {
                        Surface(
                            color = cs.primaryContainer,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    s.desktopUpdateDownloadedHint,
                                    color = cs.onPrimaryContainer,
                                    fontSize = 13.sp
                                )
                                Text(
                                    updateState.file.absolutePath,
                                    color = cs.onPrimaryContainer.copy(alpha = 0.8f),
                                    fontSize = 11.sp
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { DesktopUpdater.openFileLocation(updateState.file) },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(s.installNowBtn)
                                    }
                                    OutlinedButton(
                                        onClick = { DesktopUpdater.openUrl(updateState.htmlUrl) },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(s.openReleasePageBtn)
                                    }
                                }
                            }
                        }
                    }
                    is DesktopUpdateState.Error -> {
                        Text(updateState.message, color = cs.error, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}
