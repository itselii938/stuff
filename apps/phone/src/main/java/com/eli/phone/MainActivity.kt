package com.eli.phone

import android.Manifest
import android.net.Uri
import androidx.compose.material3.RadioButton
import androidx.compose.material.icons.filled.Shield
import android.content.Context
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
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.material.icons.filled.QrCode2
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
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.yilai.stuff.core.StuffFloatingNavBar
import com.yilai.stuff.core.StuffGlassHost
import com.yilai.stuff.core.StuffGlassFab
import com.yilai.stuff.core.StuffGlassIconButton
import com.yilai.stuff.core.StuffGlassPillButton
import com.yilai.stuff.core.StuffLiquidGlassSurface
import com.yilai.stuff.core.StuffFloatingSearchBar
import com.yilai.stuff.core.StuffHandoffs
import com.yilai.stuff.core.StuffNavTab
import com.yilai.stuff.core.StuffThemeHelper
import com.yilai.stuff.core.rememberStuffMultiplePermissionsLauncher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.min

open class MainActivity : ComponentActivity() {
    private var initialDialNumber by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(com.yilai.stuff.core.StuffResume.inject(this, savedInstanceState))
        enableEdgeToEdge()
        extractDialUri(intent)
        setContent {
            com.yilai.stuff.core.StuffThemeRoot {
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
    var showScreeningDialog by remember { mutableStateOf(false) }
    var screeningMode by remember { mutableStateOf(readScreeningMode(context)) }
    val roleManager = remember { context.getSystemService(android.app.role.RoleManager::class.java) }
    val screeningRoleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        screeningMode = readScreeningMode(context)
        if (readScreeningMode(context) != "off" &&
            roleManager?.isRoleHeld(android.app.role.RoleManager.ROLE_CALL_SCREENING) != true
        ) {
            writeScreeningMode(context, "off")
            screeningMode = "off"
            android.widget.Toast.makeText(context, "Call screening permission was not granted", android.widget.Toast.LENGTH_SHORT).show()
        }
    }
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
                        // The call log's cached name goes stale when a contact is renamed or a
                        // number is reassigned, so the live contact wins over the cache.
                        entry.copy(
                            cachedName = match.first,
                            photoUri = match.second ?: entry.photoUri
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

    val recentsListState = rememberLazyListState()
    val contactsListState = rememberLazyListState()
    val keypadListState = rememberLazyListState()
    val scrollProgress by remember(selectedTab) {
        derivedStateOf {
            val st = when (selectedTab) {
                1 -> recentsListState
                2 -> contactsListState
                else -> keypadListState
            }
            val offset = if (st.firstVisibleItemIndex > 0) 400f else st.firstVisibleItemScrollOffset.toFloat()
            min(1f, offset / 220f)
        }
    }

    StuffGlassHost(
        modifier = Modifier.fillMaxSize(),
        overlay = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 20.dp, end = 16.dp, top = lerp(8.dp, 2.dp, scrollProgress), bottom = 6.dp)
            ) {
                Text(
                    text = "Phone",
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = lerp(34.sp, 21.sp, scrollProgress),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .graphicsLayer { alpha = (1f - scrollProgress).coerceIn(0f, 1f) }
                )
                if (!isDefaultDialer) {
                    StuffGlassPillButton(
                        label = "Set Default",
                        selected = false,
                        onClick = {
                            repo.createRequestDefaultDialerIntent()?.let { roleLauncher.launch(it) }
                        }
                    )
                    Spacer(Modifier.width(8.dp))
                }
                StuffGlassIconButton(
                    icon = Icons.Default.PersonAdd,
                    contentDescription = "Add contact",
                    onClick = {
                        addDialogPrefillPhone = dialInput
                        showAddDialog = true
                    }
                )
                Spacer(Modifier.width(8.dp))
                Box {
                    StuffGlassIconButton(
                        icon = Icons.Default.MoreVert,
                        contentDescription = "More options",
                        onClick = { overflowExpanded = true }
                    )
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
                        DropdownMenuItem(
                            text = { Text("Screen unknown callers") },
                            leadingIcon = { Icon(Icons.Default.Shield, contentDescription = null) },
                            onClick = {
                                overflowExpanded = false
                                showScreeningDialog = true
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

            if (selectedTab == 1) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(top = 60.dp, start = 16.dp, end = 16.dp)
                ) {
                    StuffGlassPillButton(
                        label = "All",
                        selected = recentFilter == RecentFilter.ALL,
                        onClick = { recentFilter = RecentFilter.ALL }
                    )
                    StuffGlassPillButton(
                        label = "Missed",
                        selected = recentFilter == RecentFilter.MISSED,
                        onClick = { recentFilter = RecentFilter.MISSED }
                    )
                }
            }

            if (selectedTab == 2) {
                StuffFloatingSearchBar(
                    query = contactQuery,
                    onQueryChange = { contactQuery = it },
                    placeholder = "Search contacts & numbers",
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp)
                        .padding(top = 58.dp)
                )
            }

            if (selectedTab == 2) {
                StuffGlassFab(
                    icon = Icons.Default.Add,
                    contentDescription = "New contact",
                    onClick = {
                        addDialogPrefillPhone = ""
                        showAddDialog = true
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(end = 20.dp, bottom = 84.dp)
                )
            }

            val missedCount = remember(callLog) {
                callLog.count { it.direction == CallDirection.MISSED }
            }
            StuffFloatingNavBar(
                tabs = listOf(
                    StuffNavTab("keypad", "Keypad", Icons.Default.Dialpad),
                    StuffNavTab(
                        "recents",
                        if (missedCount > 0) "Recents ($missedCount)" else "Recents",
                        Icons.Default.History
                    ),
                    StuffNavTab("contacts", "Contacts", Icons.Default.Contacts)
                ),
                selectedId = when (selectedTab) {
                    0 -> "keypad"
                    1 -> "recents"
                    else -> "contacts"
                },
                onSelect = { id ->
                    selectedTab = when (id) {
                        "keypad" -> 0
                        "recents" -> 1
                        else -> 2
                    }
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 10.dp)
            )

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 88.dp)
            )
        }
    ) { sourceModifier ->
        Box(modifier = sourceModifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (!hasAllPerms) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(top = 76.dp)
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Allow Phone and Contacts to make and manage calls.",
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
                        listState = keypadListState,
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
                        listState = recentsListState,
                        entries = callLog,
                        filter = recentFilter,
                        onFilterChange = { recentFilter = it },
                        onClusterClick = { activeCallCluster = it },
                        onCall = { number ->
                            if (!repo.placeCall(number)) showToast("Unable to start call")
                        }
                    )

                    else -> ContactsTab(
                        listState = contactsListState,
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
            onEmail = { addr ->
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$addr"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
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

    if (showScreeningDialog) {
        AlertDialog(
            onDismissRequest = { showScreeningDialog = false },
            title = { Text("Screen unknown callers", fontWeight = FontWeight.SemiBold) },
            text = {
                Column {
                    listOf(
                        "off" to "Off",
                        "silence" to "Silence unknown callers",
                        "block" to "Block unknown callers"
                    ).forEach { (mode, label) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    writeScreeningMode(context, mode)
                                    screeningMode = mode
                                    if (mode != "off" &&
                                        roleManager?.isRoleAvailable(android.app.role.RoleManager.ROLE_CALL_SCREENING) == true &&
                                        roleManager.isRoleHeld(android.app.role.RoleManager.ROLE_CALL_SCREENING) != true
                                    ) {
                                        screeningRoleLauncher.launch(
                                            roleManager.createRequestRoleIntent(android.app.role.RoleManager.ROLE_CALL_SCREENING)
                                        )
                                    }
                                    showScreeningDialog = false
                                }
                                .padding(vertical = 10.dp)
                        ) {
                            RadioButton(selected = screeningMode == mode, onClick = null)
                            Spacer(Modifier.width(10.dp))
                            Text(label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    Text(
                        "Calls from numbers not in your contacts. Silence lets them ring without sound; block rejects them.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            },
            confirmButton = { TextButton(onClick = { showScreeningDialog = false }) { Text("Done") } }
        )
    }

    if (showAddDialog) {
        AddEditContactDialog(
            title = "New contact",
            initialName = "",
            initialPhones = listOf(addDialogPrefillPhone).filter { it.isNotBlank() },
            initialEmails = emptyList(),
            onDismiss = { showAddDialog = false },
            onSave = { name, phones, emails ->
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { repo.addContact(name, phones, emails) }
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
            initialPhones = contact.numbers,
            initialEmails = contact.emails,
            onDismiss = { editingContact = null },
            onSave = { name, phones, emails ->
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { repo.updateContact(contact.id, name, phones, emails) }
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
    listState: LazyListState,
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
            .statusBarsPadding()
            .padding(top = 68.dp)
            .navigationBarsPadding()
            .padding(start = 20.dp, end = 20.dp, bottom = 84.dp)
    ) {
        LazyColumn(
            state = listState,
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
                            Icon(Icons.Default.Call, contentDescription = "Call", tint = PhoneAccents.answer)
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
                color = if (dialInput.isNotBlank()) PhoneAccents.answer else MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = if (dialInput.isNotBlank()) PhoneAccents.onAccent else MaterialTheme.colorScheme.onSurfaceVariant,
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
    listState: LazyListState,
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

        val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = topInset + 108.dp, bottom = bottomInset + 100.dp),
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
                                    color = if (isMissed) PhoneAccents.missed else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(2.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    val (dirIcon, dirTint) = when (entry.direction) {
                                        CallDirection.MISSED, CallDirection.REJECTED ->
                                            Icons.AutoMirrored.Filled.CallMissed to PhoneAccents.missed
                                        CallDirection.OUTGOING ->
                                            Icons.AutoMirrored.Filled.CallMade to PhoneAccents.answer
                                        else ->
                                            Icons.AutoMirrored.Filled.CallReceived to PhoneAccents.incoming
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
                                        tint = PhoneAccents.answer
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
    listState: LazyListState,
    allContacts: List<PhoneContact>,
    query: String,
    onQueryChange: (String) -> Unit,
    onContactClick: (PhoneContact) -> Unit,
    onCall: (String) -> Unit,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    var myCard by remember { mutableStateOf(MyContactCardStore.load(context)) }
    var showMyCardDialog by remember { mutableStateOf(false) }

    val favorites = remember(allContacts) { allContacts.filter { it.isFavorite } }
    val filtered = remember(allContacts, query) { PhoneLogic.filterContacts(allContacts, query) }
    val grouped = remember(filtered) {
        filtered.groupBy { PhoneLogic.contactSectionLetter(it.displayName) }
    }

    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = topInset + 116.dp, bottom = bottomInset + 100.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            if (query.isBlank()) {
                item(key = "my_contact_card") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .clickable { showMyCardDialog = true }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PhoneContactAvatar(
                                displayName = myCard.name.ifBlank { "Me" },
                                photoUri = null,
                                size = 46.dp
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = myCard.name.ifBlank { "My Card" },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = myCard.phone.ifBlank { "Tap to set up your contact & share QR" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                            Icon(
                                imageVector = Icons.Default.QrCode2,
                                contentDescription = "Share my contact QR",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                }
            }

            if (filtered.isEmpty()) {
                item(key = "empty_contacts") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 64.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                Icons.Default.Contacts,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(42.dp)
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = if (query.isBlank()) "No contacts" else "No matching contacts",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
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
                                            tint = PhoneAccents.favourite,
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
                                    tint = PhoneAccents.answer
                                )
                            }
                        }
                    }
                }
            }
            }
        }
    }

    if (showMyCardDialog) {
        MyContactCardDialog(
            initialCard = myCard,
            contacts = allContacts,
            onSaved = { myCard = it },
            onDismiss = { showMyCardDialog = false }
        )
    }
}

/** Floating glass circle for header and screen actions. */
@Composable
private fun PhoneGlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp
) {
    StuffLiquidGlassSurface(modifier = modifier.size(size), shape = CircleShape) {
        IconButton(onClick = onClick, modifier = Modifier.size(size)) {
            Icon(
                icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(if (size >= 56.dp) 26.dp else 20.dp)
            )
        }
    }
}

/** Floating glass filter pill. Selection reads as a brighter pane, not a filled chip. */
@Composable
private fun PhoneGlassPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    StuffLiquidGlassSurface(shape = CircleShape) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(
                    if (selected) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
                    else Color.Transparent
                )
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 9.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}


private fun readScreeningMode(context: Context): String =
    context.getSharedPreferences("stuff_phone_settings", Context.MODE_PRIVATE)
        .getString("unknown_caller_screening", "off") ?: "off"

private fun writeScreeningMode(context: Context, mode: String) {
    context.getSharedPreferences("stuff_phone_settings", Context.MODE_PRIVATE)
        .edit().putString("unknown_caller_screening", mode).apply()
}
