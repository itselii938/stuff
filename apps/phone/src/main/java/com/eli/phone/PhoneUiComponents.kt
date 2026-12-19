package com.eli.phone

import com.yilai.stuff.core.StuffRadii
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.provider.ContactsContract
import android.telephony.PhoneNumberUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.automirrored.filled.Message
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import java.util.Locale
import kotlin.math.abs

private data class AvatarPalette(
    val container: Color,
    val content: Color
)

private val LightAvatarPalettes = listOf(
    AvatarPalette(Color(0xFFDCE3EA), Color(0xFF33414E)),
    AvatarPalette(Color(0xFFDDE5DF), Color(0xFF33413A)),
    AvatarPalette(Color(0xFFEBDFD6), Color(0xFF4E3B2F)),
    AvatarPalette(Color(0xFFE2DCEA), Color(0xFF3E3450)),
    AvatarPalette(Color(0xFFE8E2D2), Color(0xFF4A4230)),
    AvatarPalette(Color(0xFFD8E3E6), Color(0xFF2F4247)),
    AvatarPalette(Color(0xFFE8DAE0), Color(0xFF4A3540)),
    AvatarPalette(Color(0xFFE0E2E5), Color(0xFF3A3E44))
)

private val DarkAvatarPalettes = listOf(
    AvatarPalette(Color(0xFF2E3A46), Color(0xFFC7D2DC)),
    AvatarPalette(Color(0xFF2F3B33), Color(0xFFCBD8CE)),
    AvatarPalette(Color(0xFF3E332C), Color(0xFFE0D2C6)),
    AvatarPalette(Color(0xFF362F42), Color(0xFFD6CEE2)),
    AvatarPalette(Color(0xFF3B362A), Color(0xFFDED6C2)),
    AvatarPalette(Color(0xFF2A383C), Color(0xFFC6D6DA)),
    AvatarPalette(Color(0xFF3B2F34), Color(0xFFDCCBD2)),
    AvatarPalette(Color(0xFF33363B), Color(0xFFD2D6DB))
)

/**
 * Call colours are deliberately low chroma. The saturated tailwind greens and reds this
 * replaced read as stock clip art next to the rest of the launcher.
 */
object PhoneAccents {
    val answer: Color @Composable get() = MaterialTheme.colorScheme.primary
    val end: Color @Composable get() = MaterialTheme.colorScheme.error
    val missed: Color @Composable get() = MaterialTheme.colorScheme.error
    val outgoing: Color @Composable get() = MaterialTheme.colorScheme.primary
    val incoming: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
    val favourite: Color @Composable get() = MaterialTheme.colorScheme.tertiary
    val onAccent: Color @Composable get() = MaterialTheme.colorScheme.onPrimary
}

fun formatPhoneNumberNice(raw: String): String {
    if (raw.isBlank()) return ""
    return runCatching {
        PhoneNumberUtils.formatNumber(raw, Locale.UK.country) ?: raw
    }.getOrDefault(raw)
}

fun copyToClipboard(context: Context, label: String, text: String) {
    val cb = context.getSystemService(ClipboardManager::class.java) ?: return
    cb.setPrimaryClip(ClipData.newPlainText(label, text))
}

@Composable
fun PhoneContactAvatar(
    displayName: String,
    photoUri: String? = null,
    size: Dp = 44.dp,
    modifier: Modifier = Modifier
) {
    val palettes = if (isSystemInDarkTheme()) DarkAvatarPalettes else LightAvatarPalettes
    val key = displayName.trim().ifEmpty { "#" }
    val palette = palettes[abs(key.hashCode()) % palettes.size]
    val initials = remember(displayName) { PhoneLogic.contactInitials(displayName) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(palette.container)
    ) {
        if (!photoUri.isNullOrBlank()) {
            AsyncImage(
                model = photoUri,
                contentDescription = displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else if (initials == "#") {
            Icon(
                imageVector = Icons.Rounded.Person,
                contentDescription = null,
                tint = palette.content,
                modifier = Modifier.size(size * 0.52f)
            )
        } else {
            Text(
                text = initials,
                color = palette.content,
                fontWeight = FontWeight.SemiBold,
                fontSize = (size.value * 0.36f).sp
            )
        }
    }
}

@Composable
fun DaySectionHeader(
    title: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(horizontal = 20.dp, vertical = 6.dp)
    )
}

@Composable
fun QuickPillAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(StuffRadii.mediumShape)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 6.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = containerColor,
            contentColor = contentColor,
            modifier = Modifier.size(48.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = label, modifier = Modifier.size(22.dp))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun FavouriteContactChip(
    contact: PhoneContact,
    onClick: () -> Unit,
    onCall: () -> Unit
) {
    Surface(
        shape = StuffRadii.largeShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
        modifier = Modifier
            .width(100.dp)
            .clickable(onClick = onClick)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp)
        ) {
            Box(contentAlignment = Alignment.BottomEnd) {
                PhoneContactAvatar(
                    displayName = contact.displayName,
                    photoUri = contact.photoUri,
                    size = 56.dp
                )
                Surface(
                    onClick = onCall,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(24.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.Call,
                            contentDescription = "Call ${contact.displayName}",
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = contact.displayName,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallDetailBottomSheet(
    cluster: CallLogCluster,
    matchedContact: PhoneContact?,
    onDismiss: () -> Unit,
    onCall: (String) -> Unit,
    onMessage: (String) -> Unit,
    onCopyNumber: (String) -> Unit,
    onAddToContacts: (String) -> Unit,
    onViewContact: (PhoneContact) -> Unit,
    onDeleteEntries: (List<Long>) -> Unit
) {
    val primary = cluster.primary
    val title = matchedContact?.displayName ?: primary.cachedName ?: formatPhoneNumberNice(primary.number).ifBlank { "Unknown" }
    val formattedNum = formatPhoneNumberNice(primary.number)

    com.yilai.stuff.core.StuffPopupSheet(
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                PhoneContactAvatar(
                    displayName = title,
                    photoUri = matchedContact?.photoUri ?: primary.photoUri,
                    size = 56.dp
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (formattedNum.isNotBlank() && formattedNum != title) {
                        Text(
                            text = formattedNum,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                QuickPillAction(
                    icon = Icons.Rounded.Call,
                    label = "Call",
                    onClick = {
                        onDismiss()
                        onCall(primary.number)
                    },
                    containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                    contentColor = MaterialTheme.colorScheme.onSurface
                )
                QuickPillAction(
                    icon = Icons.AutoMirrored.Filled.Message,
                    label = "Message",
                    onClick = {
                        onDismiss()
                        onMessage(primary.number)
                    }
                )
                if (primary.number.isNotBlank()) {
                    QuickPillAction(
                        icon = Icons.Rounded.ContentCopy,
                        label = "Copy",
                        onClick = { onCopyNumber(primary.number) }
                    )
                }
                if (matchedContact != null) {
                    QuickPillAction(
                        icon = Icons.Rounded.Person,
                        label = "Contact",
                        onClick = {
                            onDismiss()
                            onViewContact(matchedContact)
                        }
                    )
                } else if (primary.number.isNotBlank()) {
                    QuickPillAction(
                        icon = Icons.Rounded.PersonAdd,
                        label = "Save",
                        onClick = {
                            onDismiss()
                            onAddToContacts(primary.number)
                        }
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            HorizontalDivider()
            Spacer(Modifier.height(12.dp))

            Text(
                text = "Call history (${cluster.count})",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(cluster.entries.take(15), key = { it.id }) { item ->
                    val (dirIcon, dirLabel, dirTint) = when (item.direction) {
                        CallDirection.MISSED -> Triple(Icons.AutoMirrored.Filled.CallMissed, "Missed call", MaterialTheme.colorScheme.error)
                        CallDirection.REJECTED -> Triple(Icons.AutoMirrored.Filled.CallMissed, "Declined", MaterialTheme.colorScheme.error)
                        CallDirection.OUTGOING -> Triple(Icons.AutoMirrored.Filled.CallMade, "Outgoing", PhoneAccents.answer)
                        else -> Triple(Icons.AutoMirrored.Filled.CallReceived, "Incoming", MaterialTheme.colorScheme.primary)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(dirIcon, contentDescription = null, tint = dirTint, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "${PhoneLogic.formatDayHeader(item.timestampMs)}, ${PhoneLogic.formatTime24OrShort(item.timestampMs)}",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "$dirLabel • ${PhoneLogic.formatCallDurationReadable(item.durationSec)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            OutlinedButton(
                onClick = {
                    onDeleteEntries(cluster.entries.map { it.id })
                    onDismiss()
                },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Remove from Recents")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactDetailBottomSheet(
    contact: PhoneContact,
    onDismiss: () -> Unit,
    onCall: (String) -> Unit,
    onMessage: (String) -> Unit,
    onCopyNumber: (String) -> Unit,
    onEmail: (String) -> Unit,
    onToggleFavorite: (PhoneContact) -> Unit,
    onEdit: (PhoneContact) -> Unit,
    onDeleteRequest: (PhoneContact) -> Unit,
    onCopyField: (label: String, value: String) -> Unit = { _, v -> onCopyNumber(v) },
    onOpenWebsite: (String) -> Unit = {}
) {
    com.yilai.stuff.core.StuffPopupSheet(
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                PhoneContactAvatar(
                    displayName = contact.displayName,
                    photoUri = contact.photoUri,
                    size = 64.dp
                )
                Spacer(Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = contact.displayName,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (contact.nickname.isNotBlank()) {
                        Text(
                            text = contact.nickname,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (contact.organizationSummary.isNotBlank()) {
                        Text(
                            text = contact.organizationSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (contact.isFavorite) {
                        Text(
                            text = "Favourite contact",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                IconButton(onClick = { onToggleFavorite(contact) }) {
                    Icon(
                        imageVector = if (contact.isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        contentDescription = if (contact.isFavorite) "Remove from Favourites" else "Add to Favourites",
                        tint = if (contact.isFavorite) PhoneAccents.favourite else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = {
                    onDismiss()
                    onEdit(contact)
                }) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Edit contact")
                }
            }

            Spacer(Modifier.height(16.dp))
            HorizontalDivider()
            Spacer(Modifier.height(12.dp))

            val phonesToShow = contact.labeledPhones.ifEmpty {
                contact.numbers.map { ContactFieldValue(it, "Mobile", ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE) }
            }
            if (phonesToShow.isNotEmpty()) {
                Text(
                    text = "Phone numbers",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(8.dp))

                phonesToShow.forEach { field ->
                    Surface(
                        shape = StuffRadii.mediumShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = formatPhoneNumberNice(field.value),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = field.label.ifBlank { "Mobile" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onCopyNumber(field.value) }) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy number")
                            }
                            IconButton(onClick = {
                                onDismiss()
                                onMessage(field.value)
                            }) {
                                Icon(Icons.AutoMirrored.Filled.Message, contentDescription = "Message")
                            }
                            FilledTonalButton(
                                onClick = {
                                    onDismiss()
                                    onCall(field.value)
                                },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Rounded.Call, contentDescription = "Call", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }

            val emailsToShow = contact.labeledEmails.ifEmpty {
                contact.emails.map { ContactFieldValue(it, "Home", ContactsContract.CommonDataKinds.Email.TYPE_HOME) }
            }
            if (emailsToShow.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Email",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(8.dp))
                emailsToShow.forEach { field ->
                    Surface(
                        shape = StuffRadii.mediumShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = field.value,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = field.label.ifBlank { "Email" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onCopyField("Email", field.value) }) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy email")
                            }
                            FilledTonalButton(
                                onClick = {
                                    onDismiss()
                                    onEmail(field.value)
                                },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Rounded.Email, contentDescription = "Email", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }

            val extraFields = buildList {
                if (contact.company.isNotBlank()) add("Company" to contact.company)
                if (contact.department.isNotBlank()) add("Department" to contact.department)
                if (contact.jobTitle.isNotBlank()) add("Job title" to contact.jobTitle)
                if (contact.address.isNotBlank()) add("Address" to contact.address)
                if (contact.birthday.isNotBlank()) add("Birthday" to contact.birthday)
                if (contact.notes.isNotBlank()) add("Notes" to contact.notes)
            }
            if (contact.website.isNotBlank() || extraFields.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Details",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(8.dp))
                if (contact.website.isNotBlank()) {
                    Surface(
                        shape = StuffRadii.mediumShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = contact.website,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "Website",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onCopyField("Website", contact.website) }) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy website")
                            }
                            FilledTonalButton(
                                onClick = { onOpenWebsite(contact.website) },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Rounded.OpenInNew, contentDescription = "Open website", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
                extraFields.forEach { (label, value) ->
                    Surface(
                        shape = StuffRadii.mediumShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = value,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onCopyField(label, value) }) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy $label")
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            OutlinedButton(
                onClick = {
                    onDismiss()
                    onDeleteRequest(contact)
                },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Delete contact")
            }
        }
    }
}

private val PHONE_TYPE_OPTIONS = listOf(
    ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE to "Mobile",
    ContactsContract.CommonDataKinds.Phone.TYPE_HOME to "Home",
    ContactsContract.CommonDataKinds.Phone.TYPE_WORK to "Work",
    ContactsContract.CommonDataKinds.Phone.TYPE_OTHER to "Other"
)

private val EMAIL_TYPE_OPTIONS = listOf(
    ContactsContract.CommonDataKinds.Email.TYPE_HOME to "Home",
    ContactsContract.CommonDataKinds.Email.TYPE_WORK to "Work",
    ContactsContract.CommonDataKinds.Email.TYPE_OTHER to "Other"
)

@Composable
fun AddEditContactDialog(
    title: String,
    initialDraft: ContactDraft,
    onDismiss: () -> Unit,
    onSave: (ContactDraft) -> Unit
) {
    var name by remember { mutableStateOf(initialDraft.displayName) }
    var phones by remember {
        mutableStateOf(
            initialDraft.phones.ifEmpty {
                listOf(ContactFieldValue("", "Mobile", ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE))
            }
        )
    }
    var emails by remember { mutableStateOf(initialDraft.emails) }
    var nickname by remember { mutableStateOf(initialDraft.nickname) }
    var company by remember { mutableStateOf(initialDraft.company) }
    var department by remember { mutableStateOf(initialDraft.department) }
    var jobTitle by remember { mutableStateOf(initialDraft.jobTitle) }
    var address by remember { mutableStateOf(initialDraft.address) }
    var website by remember { mutableStateOf(initialDraft.website) }
    var birthday by remember { mutableStateOf(initialDraft.birthday) }
    var notes by remember { mutableStateOf(initialDraft.notes) }

    val canSave = name.isNotBlank() &&
        (phones.any { it.value.isNotBlank() } || emails.any { it.value.isNotBlank() })

    com.yilai.stuff.core.StuffPopupSheet(
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .imePadding()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Name") },
                singleLine = true,
                shape = StuffRadii.mediumShape,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = nickname,
                onValueChange = { nickname = it },
                label = { Text("Nickname") },
                singleLine = true,
                shape = StuffRadii.mediumShape,
                modifier = Modifier.fillMaxWidth()
            )

            phones.forEachIndexed { idx, field ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = field.value,
                        onValueChange = { v ->
                            phones = phones.toMutableList().also { it[idx] = field.copy(value = v) }
                        },
                        label = { Text(if (idx == 0) "Phone number" else "Phone number ${idx + 1}") },
                        singleLine = true,
                        shape = StuffRadii.mediumShape,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        shape = StuffRadii.pillShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.clickable {
                            val curIdx = PHONE_TYPE_OPTIONS.indexOfFirst { it.first == field.type }
                            val next = PHONE_TYPE_OPTIONS[(curIdx + 1) % PHONE_TYPE_OPTIONS.size]
                            phones = phones.toMutableList().also {
                                it[idx] = field.copy(type = next.first, label = next.second)
                            }
                        }
                    ) {
                        Text(
                            text = field.label.ifBlank { "Mobile" },
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                    if (phones.size > 1) {
                        IconButton(onClick = { phones = phones.toMutableList().also { it.removeAt(idx) } }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Remove number")
                        }
                    }
                }
            }
            TextButton(onClick = {
                phones = phones + ContactFieldValue("", "Other", ContactsContract.CommonDataKinds.Phone.TYPE_OTHER)
            }) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Add number")
            }

            emails.forEachIndexed { idx, field ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = field.value,
                        onValueChange = { v ->
                            emails = emails.toMutableList().also { it[idx] = field.copy(value = v) }
                        },
                        label = { Text("Email") },
                        singleLine = true,
                        shape = StuffRadii.mediumShape,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        shape = StuffRadii.pillShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.clickable {
                            val curIdx = EMAIL_TYPE_OPTIONS.indexOfFirst { it.first == field.type }
                            val next = EMAIL_TYPE_OPTIONS[(curIdx + 1) % EMAIL_TYPE_OPTIONS.size]
                            emails = emails.toMutableList().also {
                                it[idx] = field.copy(type = next.first, label = next.second)
                            }
                        }
                    ) {
                        Text(
                            text = field.label.ifBlank { "Home" },
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                    IconButton(onClick = { emails = emails.toMutableList().also { it.removeAt(idx) } }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Remove email")
                    }
                }
            }
            TextButton(onClick = {
                emails = emails + ContactFieldValue("", "Home", ContactsContract.CommonDataKinds.Email.TYPE_HOME)
            }) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Add email")
            }

            OutlinedTextField(
                value = company,
                onValueChange = { company = it },
                label = { Text("Company") },
                singleLine = true,
                shape = StuffRadii.mediumShape,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = department,
                onValueChange = { department = it },
                label = { Text("Department") },
                singleLine = true,
                shape = StuffRadii.mediumShape,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = jobTitle,
                onValueChange = { jobTitle = it },
                label = { Text("Job title") },
                singleLine = true,
                shape = StuffRadii.mediumShape,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = address,
                onValueChange = { address = it },
                label = { Text("Address") },
                shape = StuffRadii.mediumShape,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = website,
                onValueChange = { website = it },
                label = { Text("Website") },
                singleLine = true,
                shape = StuffRadii.mediumShape,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = birthday,
                onValueChange = { birthday = it },
                label = { Text("Birthday (YYYY-MM-DD)") },
                singleLine = true,
                shape = StuffRadii.mediumShape,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Notes") },
                shape = StuffRadii.mediumShape,
                minLines = 2,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = {
                        onSave(
                            ContactDraft(
                                displayName = name.trim(),
                                phones = phones.mapNotNull { f ->
                                    f.value.trim().takeIf { it.isNotEmpty() }?.let { f.copy(value = it) }
                                },
                                emails = emails.mapNotNull { f ->
                                    f.value.trim().takeIf { it.isNotEmpty() }?.let { f.copy(value = it) }
                                },
                                nickname = nickname.trim(),
                                company = company.trim(),
                                department = department.trim(),
                                jobTitle = jobTitle.trim(),
                                address = address.trim(),
                                website = website.trim(),
                                birthday = birthday.trim(),
                                notes = notes.trim()
                            )
                        )
                    },
                    enabled = canSave,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Save")
                }
            }
        }
    }
}
