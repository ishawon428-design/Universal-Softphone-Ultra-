package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.local.ContactEntity
import com.example.data.local.SipAccountEntity
import com.example.domain.model.CallingMethod
import com.example.domain.model.DuplicateContactGroup
import com.example.domain.model.SimSlotInfo
import com.example.ui.components.ContactAvatar
import com.example.ui.components.GlassCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalSoftphoneColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactsScreen(
    contacts: List<ContactEntity>,
    duplicates: List<DuplicateContactGroup>,
    simSlots: List<SimSlotInfo>,
    sipAccounts: List<SipAccountEntity>,
    onSyncAndroidContacts: () -> Unit,
    onCallNumber: (String) -> Unit,
    onSaveContact: (Long, String, String, String, String, Boolean, Int?, CallingMethod, String) -> Unit,
    onToggleFavorite: (Long, Boolean) -> Unit,
    onSetContactRouting: (Long, CallingMethod, Int?, Long?) -> Unit,
    onToggleBlock: (Long, Boolean) -> Unit,
    onDeleteContact: (Long) -> Unit
) {
    val context = LocalContext.current
    val semantic = LocalSoftphoneColors.current

    var searchQuery by remember { mutableStateOf("") }
    var selectedGroup by remember { mutableStateOf("All") }
    var selectedContact by remember { mutableStateOf<ContactEntity?>(null) }
    var editingContact by remember { mutableStateOf<ContactEntity?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showDuplicatesDialog by remember { mutableStateOf(false) }

    val contactsPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onSyncAndroidContacts()
    }

    val groups = remember(contacts) {
        listOf("All", "Favorites") + contacts.map { it.groupName }.distinct().sorted()
    }

    val filtered = remember(contacts, searchQuery, selectedGroup) {
        contacts.filter { c ->
            val matchesGroup = when (selectedGroup) {
                "All" -> true
                "Favorites" -> c.isFavorite
                else -> c.groupName == selectedGroup
            }
            val matchesSearch = searchQuery.isBlank() ||
                c.displayName.contains(searchQuery, ignoreCase = true) ||
                c.primaryNumber.contains(searchQuery, ignoreCase = true)
            matchesGroup && matchesSearch
        }
    }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    editingContact = null
                    showAddDialog = true
                },
                modifier = Modifier.testTag("add_contact_fab")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Add Contact")
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("contacts_screen"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Contacts (${contacts.size})", style = MaterialTheme.typography.headlineSmall)
                    OutlinedButton(
                        onClick = {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.READ_CONTACTS
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) onSyncAndroidContacts()
                            else contactsPermLauncher.launch(Manifest.permission.READ_CONTACTS)
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("sync_contacts_button")
                    ) {
                        Icon(Icons.Rounded.Sync, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Sync Phone")
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search name or number") },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("contacts_search_input")
                )
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    groups.forEach { grp ->
                        FilterChip(
                            selected = selectedGroup == grp,
                            onClick = { selectedGroup = grp },
                            label = { Text(grp) }
                        )
                    }
                }
            }

            if (duplicates.isNotEmpty()) {
                item {
                    GlassCard(
                        accentBorder = semantic.amber.copy(alpha = 0.6f),
                        onClick = { showDuplicatesDialog = true }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Warning, null, tint = semantic.amber)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${duplicates.size} Duplicate Number Group(s) Detected",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "Tap to review overlapping contact entries",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            if (filtered.isEmpty()) {
                item {
                    GlassCard {
                        Text("No matching contacts", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Tap + to add a contact or Sync Phone to import Android contacts.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(filtered, key = { it.id }) { contact ->
                    GlassCard(
                        onClick = { selectedContact = contact },
                        modifier = Modifier.testTag("contact_card_${contact.id}")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ContactAvatar(contact.displayName, contact.photoUri)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = contact.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (contact.isBlocked) {
                                        StatusPill("Blocked", semantic.crimson)
                                    }
                                }
                                Text(
                                    text = contact.primaryNumber,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { onToggleFavorite(contact.id, !contact.isFavorite) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = if (contact.isFavorite) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                                    contentDescription = "Favorite",
                                    tint = if (contact.isFavorite) semantic.amber else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { onCallNumber(contact.primaryNumber) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Rounded.Call, contentDescription = "Call ${contact.displayName}")
                            }
                        }
                    }
                }
            }
        }
    }

    // Contact Details Bottom Sheet
    selectedContact?.let { contact ->
        ModalBottomSheet(onDismissRequest = { selectedContact = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ContactAvatar(contact.displayName, contact.photoUri, size = 56.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(contact.displayName, style = MaterialTheme.typography.headlineSmall)
                        Text(
                            contact.primaryNumber,
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            "Group: ${contact.groupName}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Text("Preferred Calling Method", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        CallingMethod.ASK_EVERY_TIME to "Ask",
                        CallingMethod.ALWAYS_SIM to "SIM",
                        CallingMethod.ALWAYS_SIP to "SIP"
                    ).forEach { (method, label) ->
                        FilterChip(
                            selected = contact.preferredMethod == method.name,
                            onClick = {
                                onSetContactRouting(
                                    contact.id,
                                    method,
                                    simSlots.firstOrNull()?.subscriptionId,
                                    sipAccounts.firstOrNull()?.id
                                )
                                selectedContact = contact.copy(preferredMethod = method.name)
                            },
                            label = { Text(label) }
                        )
                    }
                }

                if (contact.notes.isNotBlank()) {
                    Text("Notes: ${contact.notes}", style = MaterialTheme.typography.bodySmall)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            onCallNumber(contact.primaryNumber)
                            selectedContact = null
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Call, null)
                        Spacer(Modifier.width(6.dp))
                        Text("Call")
                    }
                    OutlinedButton(
                        onClick = {
                            editingContact = contact
                            selectedContact = null
                            showAddDialog = true
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Edit")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(
                        onClick = {
                            onToggleBlock(contact.id, !contact.isBlocked)
                            selectedContact = null
                        }
                    ) {
                        Icon(Icons.Rounded.Block, null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (contact.isBlocked) "Unblock" else "Block Caller")
                    }
                    TextButton(
                        onClick = {
                            onDeleteContact(contact.id)
                            selectedContact = null
                        }
                    ) {
                        Icon(Icons.Rounded.Delete, null, tint = semantic.crimson)
                        Spacer(Modifier.width(6.dp))
                        Text("Delete", color = semantic.crimson)
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showAddDialog) {
        ContactEditorDialog(
            initial = editingContact,
            onDismiss = { showAddDialog = false },
            onSave = { name, number, secondary, group, fav, slot, method, notes ->
                onSaveContact(
                    editingContact?.id ?: 0L,
                    name,
                    number,
                    secondary,
                    group,
                    fav,
                    slot,
                    method,
                    notes
                )
                showAddDialog = false
            }
        )
    }

    if (showDuplicatesDialog) {
        AlertDialog(
            onDismissRequest = { showDuplicatesDialog = false },
            title = { Text("Duplicate Phone Numbers") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    duplicates.forEach { group ->
                        Text(
                            text = "Ending in ${group.normalizedNumber}: ${group.contactNames.joinToString(", ")}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDuplicatesDialog = false }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun ContactEditorDialog(
    initial: ContactEntity?,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, Boolean, Int?, CallingMethod, String) -> Unit
) {
    var name by remember { mutableStateOf(initial?.displayName.orEmpty()) }
    var number by remember { mutableStateOf(initial?.primaryNumber.orEmpty()) }
    var secondary by remember { mutableStateOf(initial?.secondaryNumber.orEmpty()) }
    var group by remember { mutableStateOf(initial?.groupName ?: "General") }
    var speedSlot by remember { mutableStateOf(initial?.speedDialSlot?.toString().orEmpty()) }
    var notes by remember { mutableStateOf(initial?.notes.orEmpty()) }
    var favorite by remember { mutableStateOf(initial?.isFavorite ?: false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add Contact" else "Edit Contact") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Display Name") },
                    singleLine = true,
                    modifier = Modifier.testTag("contact_name_input")
                )
                OutlinedTextField(
                    value = number,
                    onValueChange = { number = it },
                    label = { Text("Phone Number or SIP URI") },
                    singleLine = true,
                    modifier = Modifier.testTag("contact_number_input")
                )
                OutlinedTextField(
                    value = secondary,
                    onValueChange = { secondary = it },
                    label = { Text("Secondary Number (optional)") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = group,
                    onValueChange = { group = it },
                    label = { Text("Group (Work, Family, VIP)") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = speedSlot,
                    onValueChange = { speedSlot = it.filter { c -> c.isDigit() }.take(1) },
                    label = { Text("Speed Dial Slot (1-9, optional)") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes") }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val slot = speedSlot.toIntOrNull()?.takeIf { it in 1..9 }
                    val method = initial?.preferredMethod?.let {
                        runCatching { CallingMethod.valueOf(it) }.getOrNull()
                    } ?: CallingMethod.ASK_EVERY_TIME
                    onSave(name, number, secondary, group, favorite, slot, method, notes)
                },
                enabled = number.isNotBlank(),
                modifier = Modifier.testTag("contact_save_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
