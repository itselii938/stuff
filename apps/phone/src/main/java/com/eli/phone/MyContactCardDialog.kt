package com.eli.phone

import com.yilai.stuff.core.StuffRadii
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.provider.ContactsContract
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.core.content.ContextCompat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.yilai.stuff.core.StuffShareSheet

data class MyContactCard(
    val name: String = "",
    val phone: String = "",
    val email: String = "",
    val company: String = "",
    val notes: String = ""
) {
    fun toVCard(): String = buildString {
        appendLine("BEGIN:VCARD")
        appendLine("VERSION:3.0")
        if (name.isNotBlank()) appendLine("FN:$name")
        if (phone.isNotBlank()) appendLine("TEL;TYPE=CELL:$phone")
        if (email.isNotBlank()) appendLine("EMAIL:$email")
        if (company.isNotBlank()) appendLine("ORG:$company")
        if (notes.isNotBlank()) appendLine("NOTE:$notes")
        append("END:VCARD")
    }
}

object MyContactCardStore {
    private const val PREFS = "stuff_my_contact_card"

    fun load(context: Context): MyContactCard {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return MyContactCard(
            name = p.getString("name", "").orEmpty(),
            phone = p.getString("phone", "").orEmpty(),
            email = p.getString("email", "").orEmpty(),
            company = p.getString("company", "").orEmpty(),
            notes = p.getString("notes", "").orEmpty()
        )
    }

    fun save(context: Context, card: MyContactCard) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("name", card.name.trim())
            .putString("phone", card.phone.trim())
            .putString("email", card.email.trim())
            .putString("company", card.company.trim())
            .putString("notes", card.notes.trim())
            .apply()
    }
}

fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap? {
    if (content.isBlank()) return null
    return runCatching {
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        for (x in 0 until sizePx) {
            for (y in 0 until sizePx) {
                bmp.setPixel(x, y, if (matrix.get(x, y)) AndroidColor.BLACK else AndroidColor.WHITE)
            }
        }
        bmp
    }.getOrNull()
}

private fun lookupContactExtras(context: Context, contact: PhoneContact): MyContactCard {
    var email = ""
    var company = ""
    var notes = ""
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
        val idStr = contact.id.toString()
        runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Email.ADDRESS),
                "${ContactsContract.CommonDataKinds.Email.CONTACT_ID} = ?",
                arrayOf(idStr),
                null
            )?.use { c ->
                if (c.moveToFirst()) email = c.getString(0).orEmpty()
            }
        }
        runCatching {
            context.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Organization.COMPANY,
                    ContactsContract.CommonDataKinds.Note.NOTE,
                    ContactsContract.Data.MIMETYPE
                ),
                "${ContactsContract.Data.CONTACT_ID} = ? AND (${ContactsContract.Data.MIMETYPE} = ? OR ${ContactsContract.Data.MIMETYPE} = ?)",
                arrayOf(
                    idStr,
                    ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE,
                    ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE
                ),
                null
            )?.use { c ->
                while (c.moveToNext()) {
                    val mime = c.getString(2).orEmpty()
                    if (mime == ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE && company.isBlank()) {
                        company = c.getString(0).orEmpty()
                    } else if (mime == ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE && notes.isBlank()) {
                        notes = c.getString(1).orEmpty()
                    }
                }
            }
        }
    }
    return MyContactCard(
        name = contact.displayName,
        phone = contact.primaryNumber,
        email = email,
        company = company,
        notes = notes
    )
}

@Composable
fun MyContactCardDialog(
    initialCard: MyContactCard,
    contacts: List<PhoneContact> = emptyList(),
    onSaved: (MyContactCard) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var editing by remember { mutableStateOf(initialCard.name.isBlank() && initialCard.phone.isBlank()) }
    var showContactPicker by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf(initialCard.name) }
    var phone by remember { mutableStateOf(initialCard.phone) }
    var email by remember { mutableStateOf(initialCard.email) }
    var company by remember { mutableStateOf(initialCard.company) }
    var notes by remember { mutableStateOf(initialCard.notes) }

    val currentCard = MyContactCard(name, phone, email, company, notes)
    val qrBitmap = remember(currentCard, editing) {
        if (!editing && (currentCard.name.isNotBlank() || currentCard.phone.isNotBlank())) {
            generateQrBitmap(currentCard.toVCard(), 520)
        } else null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editing) "Edit My Card" else "My Contact QR") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (editing) {
                    if (contacts.isNotEmpty()) {
                        OutlinedButton(
                            onClick = { showContactPicker = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Choose from Contacts")
                        }
                    }
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Full name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone number") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = company, onValueChange = { company = it }, label = { Text("Company / Org") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") }, maxLines = 3, modifier = Modifier.fillMaxWidth())
                } else {
                    if (qrBitmap != null) {
                        Box(
                            modifier = Modifier
                                .size(220.dp)
                                .clip(StuffRadii.largeShape)
                                .background(Color.White)
                                .padding(12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                bitmap = qrBitmap.asImageBitmap(),
                                contentDescription = "My Contact QR Code",
                                modifier = Modifier.size(196.dp)
                            )
                        }
                    }
                    Text(
                        text = currentCard.name.ifBlank { "My Card" },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (currentCard.phone.isNotBlank()) {
                        Text(currentCard.phone, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (currentCard.email.isNotBlank()) {
                        Text(currentCard.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (currentCard.company.isNotBlank()) {
                        Text(currentCard.company, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Scan with any camera to add your contact.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            if (editing) {
                TextButton(
                    onClick = {
                        MyContactCardStore.save(context, currentCard)
                        onSaved(currentCard)
                        editing = false
                    }
                ) { Text("Save") }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { editing = true }) { Text("Edit") }
                    TextButton(
                        onClick = {
                            StuffShareSheet.shareText(context, currentCard.toVCard(), currentCard.name.ifBlank { "My Contact" })
                        }
                    ) { Text("Share") }
                    TextButton(onClick = onDismiss) { Text("Done") }
                }
            }
        },
        dismissButton = {
            if (editing) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )

    if (showContactPicker) {
        var search by remember { mutableStateOf("") }
        val matches = remember(contacts, search) { PhoneLogic.filterContacts(contacts, search) }
        AlertDialog(
            onDismissRequest = { showContactPicker = false },
            title = { Text("Select Contact") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        label = { Text("Search contacts") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyColumn(modifier = Modifier.heightIn(max = 280.dp)) {
                        items(matches, key = { it.id }) { contact ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val filled = lookupContactExtras(context, contact)
                                        name = filled.name
                                        phone = filled.phone
                                        email = filled.email
                                        company = filled.company
                                        notes = filled.notes
                                        showContactPicker = false
                                    }
                                    .padding(vertical = 10.dp, horizontal = 4.dp)
                            ) {
                                Text(contact.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                if (contact.primaryNumber.isNotBlank()) {
                                    Text(
                                        contact.primaryNumber,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showContactPicker = false }) { Text("Close") }
            }
        )
    }
}
