package com.eli.phone

import android.Manifest
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.automirrored.filled.Message
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Voicemail
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.yilai.stuff.core.StuffHandoffs
import com.yilai.stuff.core.StuffThemeHelper
import com.yilai.stuff.core.rememberStuffMultiplePermissionsLauncher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

open class MainActivity : ComponentActivity() {
    private var initialDialNumber by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        extractDialUri(intent)
        setContent {
            val isDark = StuffThemeHelper.isDarkTheme()
            val scheme = if (isDark) dynamicDarkColorScheme(this) else dynamicLightColorScheme(this)
            MaterialTheme(colorScheme = scheme) {
                PhoneAppRoot(initialDialNumber = initialDialNumber)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractDialUri(intent)
    }

    private fun extractDialUri(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme == "tel") {
            initialDialNumber = data.schemeSpecificPart.orEmpty()
        }
    }
}

private val PHONE_PERMISSIONS = arrayOf(
    Manifest.permission.READ_CONTACTS,
    Manifest.permission.WRITE_CONTACTS,
    Manifest.permission.READ_CALL_LOG,
    Manifest.permission.WRITE_CALL_LOG,
    Manifest.permission.CALL_PHONE,
    Manifest.permission.READ_PHONE_STATE
)

private enum class RecentFilter {
    ALL,
    MISSED
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhoneAppRoot(initialDialNumber: String = "") {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val repo = remember(context) { PhoneRepository(context) }
    val snackbarHostState = remember { SnackbarHostState() }

    var selectedTab by remember { mutableIntStateOf(0) }
    var dialInput by remember { mutableStateOf(initialDialNumber) }
    var contacts by remember { mutableStateOf<List<PhoneContact>>(emptyList()) }
    var callLog by remember { mutableStateOf<List<CallLogEntry>>(emptyList()) }
    var contactQuery by remember { mutableStateOf("") }
    var recentFilter by remember { mutableStateOf(RecentFilter.ALL) }
    var isDefaultDialer by remember { mutableStateOf(repo.isDefaultDialer()) }
    var hasAllPerms by remember { mutableStateOf(PHONE_PERMISSIONS.all { repo.hasPermission(it) }) }

    var overflowExpanded by remember { mutableStateOf(false) }
    var showAddDialog by remember { mutableStateOf(false) }
    var addDialogPrefillPhone by remember { mutableStateOf("") }
    var editingContact by remember { mutableStateOf<PhoneContact?>(null) }
    var deleteConfirmContact by remember { mutableStateOf<PhoneContact?>(null) }
    var showClearRecentsConfirm by remember { mutableStateOf(false) }
    var activeCallCluster by remember { mutableStateOf<CallLogCluster?>(null) }
    var activeContactSheet by remember { mutableStateOf<PhoneContact?>(null) }

    fun showToast(msg: String) {
        scope.launch { snackbarHostState.showSnackbar(msg) }
    }

    fun refreshDataAsync() {
        hasAllPerms = PHONE_PERMISSIONS.all { repo.hasPermission(it) }
        isDefaultDialer = repo.isDefaultDialer()
        scope.launch {
            val (loadedContacts, loadedCalls) = withContext(Dispatchers.IO) {
                val c = repo.loadContacts()
                val rawCalls = repo.loadCallLog()
                val phoneToPhoto = mutableMapOf<String, Pair<String, String?>>()
                c.forEach { contact ->
                    contact.numbers.forEach { num ->
                        phoneToPhoto[PhoneLogic.normalizeNumberKey(num)] = contact.displayName to contact.photoUri
                    }
                }
                val enrichedCalls = rawCalls.map { entry ->
                    val match = phoneToPhoto[PhoneLogic.normalizeNumberKey(entry.number)]
                    if (match != null) {
                        entry.copy(
                            cachedName = entry.cachedName ?: match.first,
                            photoUri = entry.photoUri ?: match.second
                        )
                    } else {
                        entry
                    }
                }
                c to enrichedCalls
            }
            contacts = loadedContacts
            callLog = loadedCalls
        }
    }

    val permLauncher = rememberStuffMultiplePermissionsLauncher("phone") {
        refreshDataAsync()
    }

    val roleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        isDefaultDialer = repo.isDefaultDialer()
    }

    LaunchedEffect(initialDialNumber) {
        if (initialDialNumber.isNotBlank()) {
            dialInput = initialDialNumber
            selectedTab = 0
        }
    }

    LaunchedEffect(Unit) {
        refreshDataAsync()
        if (!hasAllPerms) {
            permLauncher.launch(PHONE_PERMISSIONS)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshDataAsync()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun findMatchingContact(number: String, name: String?): PhoneContact? {
        val key = PhoneLogic.normalizeNumberKey(number)
        if (key.isNotEmpty()) {
            contacts.firstOrNull { c -> c.numbers.any { PhoneLogic.normalizeNumberKey(it) == key } }
                ?.let { return it }
        }
        if (!name.isNullOrBlank()) {
            return contacts.firstOrNull { it.displayName.equals(name, ignoreCase = true) }
        }
        return null
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Phone", fontWeight = FontWeight.SemiBold) },
                actions = {
                    if (!isDefaultDialer) {
                        FilledTonalButton(
                            onClick = {
                                repo.createRequestDefaultDialerIntent()?.let { roleLauncher.launch(it) }
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier.padding(end = 4.dp)
                        ) {
                            Text("Set Default", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    IconButton(onClick = {
                        addDialogPrefillPhone = dialInput
                        showAddDialog = true
                    }) {
                        Icon(Icons.Default.PersonAdd, contentDescription = "Add contact")
                    }
                    Box {
                        IconButton(onClick = { overflowExpanded = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "More options")
                        }
                        DropdownMenu(
                            expanded = overflowExpanded,
                            onDismissRequest = { overflowExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Call voicemail") },
                                leadingIcon = { Icon(Icons.Default.Voicemail, contentDescription = null) },
                                onClick = {
                                    overflowExpanded = false
                                    val vm = repo.getVoicemailNumber()
                                    if (!vm.isNullOrBlank()) {
                                        repo.placeCall(vm)
                                    } else {
                                        showToast("No voicemail number configured on SIM")
                                    }
                                }
                            )
                            if (callLog.isNotEmpty()) {
                                DropdownMenuItem(
                                    text = { Text("Clear Recents") },
                                    leadingIcon = { Icon(Icons.Default.DeleteSweep, contentDescription = null) },
                                    onClick = {
                                        overflowExpanded = false
                                        showClearRecentsConfirm = true
                                    }
                                )
                            }
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            if (selectedTab == 2) {
                FloatingActionButton(
                    onClick = {
                        addDialogPrefillPhone = ""
                        showAddDialog = true
                    }
                ) {
                    Icon(Icons.Default.Add, contentDescription = "New contact")
                }
            }
        },
        bottomBar = {
            val missedCount = remember(callLog) {
                callLog.count { it.direction == CallDirection.MISSED }
            }
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.Dialpad, contentDescription = null) },
                    label = { Text("Keypad") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.History, contentDescription = null) },
                    label = {
                        Text(if (missedCount > 0) "Recents ($missedCount)" else "Recents")
                    }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.Contacts, contentDescription = null) },
                    label = { Text("Contacts") }
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (!hasAllPerms) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Allow Phone, Contacts & Call Log permissions to place and manage calls.",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { permLauncher.launch(PHONE_PERMISSIONS) }) {
                            Text("Allow")
                        }
                    }
                }
            }

            when (selectedTab) {
                0 -> KeypadTab(
                    dialInput = dialInput,
                    t9Matches = remember(contacts, dialInput) { PhoneLogic.matchT9(contacts, dialInput) },
                    onAppend = { dialInput += it },
                    onBackspace = { if (dialInput.isNotEmpty()) dialInput = dialInput.dropLast(1) },
                    onClearAll = { dialInput = "" },
                    onCall = { number ->
                        if (!repo.placeCall(number)) {
                            showToast("Unable to start call")
                        }
                    },
                    onVoicemail = {
                        val vm = repo.getVoicemailNumber()
                        if (!vm.isNullOrBlank()) {
                            repo.placeCall(vm)
                        } else {
                            showToast("No voicemail number configured")
                        }
                    },
                    onMessage = { number -> StuffHandoffs.openSms(context, number) },
                    onAddToContact = {
                        addDialogPrefillPhone = dialInput
                        showAddDialog = true
                    },
                    onCopy = {
                        copyToClipboard(context, "Phone number", dialInput)
                        showToast("Number copied")
                    }
                )

                1 -> RecentsTab(
                    entries = callLog,
                    filter = recentFilter,
                    onFilterChange = { recentFilter = it },
                    onClusterClick = { activeCallCluster = it },
                    onCall = { number ->
                        if (!repo.placeCall(number)) showToast("Unable to start call")
                    }
                )

                else -> ContactsTab(
                    allContacts = contacts,
                    query = contactQuery,
                    onQueryChange = { contactQuery = it },
                    onContactClick = { activeContactSheet = it },
                    onCall = { number ->
                        if (!repo.placeCall(number)) showToast("Unable to start call")
                    },
                    onMessage = { number -> StuffHandoffs.openSms(context, number) }
                )
            }
        }
    }

    activeCallCluster?.let { cluster ->
        CallDetailBottomSheet(
            cluster = cluster,
            matchedContact = findMatchingContact(cluster.primary.number, cluster.primary.cachedName),
            onDismiss = { activeCallCluster = null },
            onCall = { number -> repo.placeCall(number) },
            onMessage = { number -> StuffHandoffs.openSms(context, number) },
            onCopyNumber = { num ->
                copyToClipboard(context, "Phone number", num)
                showToast("Number copied")
            },
            onAddToContacts = { num ->
                addDialogPrefillPhone = num
                showAddDialog = true
            },
            onViewContact = { activeContactSheet = it },
            onDeleteEntries = { ids ->
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { repo.deleteCallLogEntries(ids) }
                    if (ok) {
                        refreshDataAsync()
                        showToast("Removed from Recents")
                    } else {
                        showToast("Permission required to modify call log")
                    }
                }
            }
        )
    }

    activeContactSheet?.let { contact ->
        val freshContact = contacts.firstOrNull { it.id == contact.id } ?: contact
        ContactDetailBottomSheet(
            contact = freshContact,
            onDismiss = { activeContactSheet = null },
            onCall = { repo.placeCall(it) },
            onMessage = { StuffHandoffs.openSms(context, it) },
            onCopyNumber = { num ->
                copyToClipboard(context, "Phone number", num)
                showToast("Number copied")
            },
            onToggleFavorite = { target ->
                scope.launch {
                    val nextFav = !target.isFavorite
                    val ok = withContext(Dispatchers.IO) { repo.toggleFavorite(target.id, nextFav) }
                    if (ok) refreshDataAsync()
                }
            },
            onEdit = { editingContact = it },
            onDeleteRequest = { deleteConfirmContact = it }
        )
    }

    if (showAddDialog) {
        AddEditContactDialog(
            title = "New contact",
            initialName = "",
            initialPhone = addDialogPrefillPhone,
            onDismiss = { showAddDialog = false },
            onSave = { name, phone ->
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { repo.addContact(name, phone) }
                    if (ok) {
                        showAddDialog = false
                        refreshDataAsync()
                        showToast("Contact saved")
                    } else {
                        showToast("Unable to save contact")
                    }
                }
            }
        )
    }

    editingContact?.let { contact ->
        AddEditContactDialog(
            title = "Edit contact",
            initialName = contact.displayName,
            initialPhone = contact.primaryNumber,
            onDismiss = { editingContact = null },
            onSave = { name, phone ->
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { repo.updateContact(contact.id, name, phone) }
                    if (ok) {
                        editingContact = null
                        refreshDataAsync()
                        showToast("Contact updated")
                    } else {
                        showToast("Unable to update contact")
                    }
                }
            }
        )
    }

    deleteConfirmContact?.let { contact ->
        AlertDialog(
            onDismissRequest = { deleteConfirmContact = null },
            title = { Text("Delete contact?") },
            text = { Text("Remove ${contact.displayName} from your contacts?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        val targetId = contact.id
                        deleteConfirmContact = null
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) { repo.deleteContact(targetId) }
                            if (ok) {
                                refreshDataAsync()
                                showToast("Contact deleted")
                            }
                        }
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmContact = null }) { Text("Cancel") }
            }
        )
    }

    if (showClearRecentsConfirm) {
        AlertDialog(
            onDismissRequest = { showClearRecentsConfirm = false },
            title = { Text("Clear recent calls?") },
            text = { Text("This will remove all entries from your call history.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearRecentsConfirm = false
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) { repo.clearCallLog() }
                            if (ok) {
                                refreshDataAsync()
                                showToast("Call history cleared")
                            }
                        }
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("Clear all") }
            },
            dismissButton = {
                TextButton(onClick = { showClearRecentsConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun KeypadTab(
    dialInput: String,
    t9Matches: List<PhoneContact>,
    onAppend: (String) -> Unit,
    onBackspace: () -> Unit,
    onClearAll: () -> Unit,
    onCall: (String) -> Unit,
    onVoicemail: () -> Unit,
    onMessage: (String) -> Unit,
    onAddToContact: () -> Unit,
    onCopy: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val toneGenerator = remember {
        runCatching { ToneGenerator(AudioManager.STREAM_DTMF, 65) }.getOrNull()
    }
    DisposableEffect(Unit) {
        onDispose { runCatching { toneGenerator?.release() } }
    }

    fun playDigitFeedback(digit: String) {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        val tone = when (digit) {
            "0" -> ToneGenerator.TONE_DTMF_0
            "1" -> ToneGenerator.TONE_DTMF_1
            "2" -> ToneGenerator.TONE_DTMF_2
            "3" -> ToneGenerator.TONE_DTMF_3
            "4" -> ToneGenerator.TONE_DTMF_4
            "5" -> ToneGenerator.TONE_DTMF_5
            "6" -> ToneGenerator.TONE_DTMF_6
            "7" -> ToneGenerator.TONE_DTMF_7
            "8" -> ToneGenerator.TONE_DTMF_8
            "9" -> ToneGenerator.TONE_DTMF_9
            "*" -> ToneGenerator.TONE_DTMF_S
            "#" -> ToneGenerator.TONE_DTMF_P
            else -> null
        }
        if (tone != null) {
            runCatching { toneGenerator?.startTone(tone, 90) }
        }
    }

    val keys = remember {
        listOf(
            listOf("1" to "VM", "2" to "ABC", "3" to "DEF"),
            listOf("4" to "GHI", "5" to "JKL", "6" to "MNO"),
            listOf("7" to "PQRS", "8" to "TUV", "9" to "WXYZ"),
            listOf("*" to "", "0" to "+", "#" to "")
        )
    }

    val formattedDial = remember(dialInput) { formatPhoneNumberNice(dialInput) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp)
    ) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(vertical = 4.dp)
        ) {
            items(t9Matches.take(6), key = { it.id }) { contact ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onCall(contact.primaryNumber) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PhoneContactAvatar(
                            displayName = contact.displayName,
                            photoUri = contact.photoUri,
                            size = 40.dp
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = contact.displayName,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = formatPhoneNumberNice(contact.primaryNumber),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { onMessage(contact.primaryNumber) }) {
                            Icon(Icons.AutoMirrored.Filled.Message, contentDescription = "Message")
                        }
                        IconButton(onClick = { onCall(contact.primaryNumber) }) {
                            Icon(Icons.Default.Call, contentDescription = "Call", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }

            if (dialInput.isNotBlank() && t9Matches.isEmpty()) {
                item(key = "add_new_chip") {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        FilledTonalButton(onClick = onAddToContact) {
                            Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Create contact")
                        }
                    }
                }
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .combinedClickable(
                            enabled = dialInput.isNotBlank(),
                            onClick = {},
                            onLongClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onCopy()
                            }
                        )
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                ) {
                    val textSize = when {
                        formattedDial.length <= 12 -> 34.sp
                        formattedDial.length <= 16 -> 27.sp
                        else -> 21.sp
                    }
                    Text(
                        text = formattedDial.ifEmpty { " " },
                        fontSize = textSize,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    )
                }

                AnimatedVisibility(visible = dialInput.isNotEmpty()) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .combinedClickable(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onBackspace()
                                },
                                onLongClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onClearAll()
                                }
                            )
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Backspace,
                            contentDescription = "Backspace",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            keys.forEach { row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    row.forEach { (digit, sub) ->
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            tonalElevation = 1.dp,
                            modifier = Modifier
                                .size(width = 86.dp, height = 62.dp)
                                .clip(CircleShape)
                                .combinedClickable(
                                    onClick = {
                                        playDigitFeedback(digit)
                                        onAppend(digit)
                                    },
                                    onLongClick = {
                                        when (digit) {
                                            "0" -> {
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                onAppend("+")
                                            }
                                            "1" -> {
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                onVoicemail()
                                            }
                                        }
                                    }
                                )
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = digit,
                                    fontSize = 25.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                if (sub.isNotEmpty()) {
                                    Text(
                                        text = sub,
                                        fontSize = 10.sp,
                                        letterSpacing = 0.8.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            Surface(
                onClick = {
                    if (dialInput.isNotBlank()) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onCall(dialInput)
                    }
                },
                enabled = dialInput.isNotBlank(),
                shape = RoundedCornerShape(28.dp),
                color = if (dialInput.isNotBlank()) Color(0xFF16A34A) else MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = if (dialInput.isNotBlank()) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(bottom = 14.dp)
                    .size(width = 112.dp, height = 56.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Default.Call, contentDescription = "Call", modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Call", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                }
            }
        }
    }
}

@Composable
private fun RecentsTab(
    entries: List<CallLogEntry>,
    filter: RecentFilter,
    onFilterChange: (RecentFilter) -> Unit,
    onClusterClick: (CallLogCluster) -> Unit,
    onCall: (String) -> Unit
) {
    val visibleEntries = remember(entries, filter) {
        when (filter) {
            RecentFilter.ALL -> entries
            RecentFilter.MISSED -> entries.filter {
                it.direction == CallDirection.MISSED || it.direction == CallDirection.REJECTED
            }
        }
    }
    val sections = remember(visibleEntries) { PhoneLogic.groupCallLogsByDay(visibleEntries) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
        ) {
            FilterChip(
                selected = filter == RecentFilter.ALL,
                onClick = { onFilterChange(RecentFilter.ALL) },
                label = { Text("All") }
            )
            FilterChip(
                selected = filter == RecentFilter.MISSED,
                onClick = { onFilterChange(RecentFilter.MISSED) },
                label = { Text("Missed") }
            )
        }

        if (sections.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Default.History,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(42.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (filter == RecentFilter.MISSED) "No missed calls" else "No recent calls",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            return
        }

        LazyColumn(
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            sections.forEach { section ->
                item(key = "header_${section.dayKey}") {
                    DaySectionHeader(title = section.label)
                }
                items(section.clusters, key = { it.primary.id }) { cluster ->
                    val entry = cluster.primary
                    val displayTitle = entry.cachedName ?: formatPhoneNumberNice(entry.number).ifBlank { "Unknown" }
                    val titleWithCount = if (cluster.count > 1) "$displayTitle (${cluster.count})" else displayTitle
                    val isMissed = entry.direction == CallDirection.MISSED || entry.direction == CallDirection.REJECTED

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onClusterClick(cluster) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PhoneContactAvatar(
                                displayName = displayTitle,
                                photoUri = entry.photoUri,
                                size = 44.dp
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = titleWithCount,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isMissed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(2.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    val (dirIcon, dirTint) = when (entry.direction) {
                                        CallDirection.MISSED, CallDirection.REJECTED ->
                                            Icons.AutoMirrored.Filled.CallMissed to MaterialTheme.colorScheme.error
                                        CallDirection.OUTGOING ->
                                            Icons.AutoMirrored.Filled.CallMade to Color(0xFF16A34A)
                                        else ->
                                            Icons.AutoMirrored.Filled.CallReceived to MaterialTheme.colorScheme.primary
                                    }
                                    Icon(dirIcon, contentDescription = null, tint = dirTint, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    val sub = buildString {
                                        append(PhoneLogic.formatTime24OrShort(entry.timestampMs))
                                        if (entry.durationSec > 0L) {
                                            append(" • ")
                                            append(PhoneLogic.formatCallDurationReadable(entry.durationSec))
                                        }
                                    }
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (entry.number.isNotBlank()) {
                                IconButton(onClick = { onCall(entry.number) }) {
                                    Icon(
                                        Icons.Default.Call,
                                        contentDescription = "Call $displayTitle",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ContactsTab(
    allContacts: List<PhoneContact>,
    query: String,
    onQueryChange: (String) -> Unit,
    onContactClick: (PhoneContact) -> Unit,
    onCall: (String) -> Unit,
    onMessage: (String) -> Unit
) {
    val favorites = remember(allContacts) { allContacts.filter { it.isFavorite } }
    val filtered = remember(allContacts, query) { PhoneLogic.filterContacts(allContacts, query) }
    val grouped = remember(filtered) {
        filtered.groupBy { PhoneLogic.contactSectionLetter(it.displayName) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = { Text("Search contacts & numbers") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear search")
                    }
                }
            },
            singleLine = true,
            shape = CircleShape,
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                unfocusedBorderColor = Color.Transparent
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        )

        if (filtered.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Default.Contacts,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(42.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (query.isBlank()) "No contacts yet" else "No matching contacts",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            return
        }

        LazyColumn(
            contentPadding = PaddingValues(bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (query.isBlank() && favorites.isNotEmpty()) {
                item(key = "favourites_header") {
                    DaySectionHeader(title = "Favourites")
                }
                item(key = "favourites_row") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(favorites, key = { "fav_${it.id}" }) { contact ->
                            FavouriteContactChip(
                                contact = contact,
                                onClick = { onContactClick(contact) },
                                onCall = { onCall(contact.primaryNumber) }
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }

            grouped.forEach { (letter, sectionContacts) ->
                if (query.isBlank()) {
                    item(key = "letter_$letter") {
                        DaySectionHeader(title = letter)
                    }
                }
                items(sectionContacts, key = { it.id }) { contact ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onContactClick(contact) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PhoneContactAvatar(
                                displayName = contact.displayName,
                                photoUri = contact.photoUri,
                                size = 44.dp
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = contact.displayName,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (contact.isFavorite) {
                                        Spacer(Modifier.width(4.dp))
                                        Icon(
                                            Icons.Default.Star,
                                            contentDescription = "Favourite",
                                            tint = Color(0xFFF59E0B),
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = formatPhoneNumberNice(contact.primaryNumber),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { onMessage(contact.primaryNumber) }) {
                                Icon(Icons.AutoMirrored.Filled.Message, contentDescription = "Message")
                            }
                            IconButton(onClick = { onCall(contact.primaryNumber) }) {
                                Icon(
                                    Icons.Default.Call,
                                    contentDescription = "Call",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
