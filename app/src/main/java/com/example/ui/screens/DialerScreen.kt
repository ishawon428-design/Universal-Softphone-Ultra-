package com.example.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material.icons.rounded.WifiCalling3
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.ContactEntity
import com.example.data.local.SipAccountEntity
import com.example.data.local.SoftphoneRepository
import com.example.data.local.UserSettings
import com.example.domain.model.CallTransport
import com.example.domain.model.SimSlotInfo
import com.example.ui.components.ContactAvatar
import com.example.ui.components.GlassCard
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalSoftphoneColors

private val dialKeys = listOf(
    listOf("1" to "", "2" to "ABC", "3" to "DEF"),
    listOf("4" to "GHI", "5" to "JKL", "6" to "MNO"),
    listOf("7" to "PQRS", "8" to "TUV", "9" to "WXYZ"),
    listOf("*" to "", "0" to "+", "#" to "")
)

private val countryCodes = listOf("+1", "+44", "+49", "+33", "+61", "+81", "+91", "+880", "+971")

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DialerScreen(
    digits: String,
    settings: UserSettings,
    contacts: List<ContactEntity>,
    speedDial: List<ContactEntity>,
    simSlots: List<SimSlotInfo>,
    sipAccounts: List<SipAccountEntity>,
    selectedTransport: CallTransport,
    selectedSimSubId: Int?,
    selectedSipAccountId: Long?,
    onAppendDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    onClearDigits: () -> Unit,
    onSelectDigits: (String) -> Unit,
    onCountryCodeSelected: (String) -> Unit,
    onToggleAskBeforeCalling: (Boolean) -> Unit,
    onSelectTransport: (CallTransport, Int?, Long?) -> Unit,
    onPlaceCall: (String, CallTransport?) -> Unit
) {
    val semantic = LocalSoftphoneColors.current
    var showCountryMenu by remember { mutableStateOf(false) }

    val t9Matches = remember(digits, contacts) {
        if (digits.isBlank()) emptyList()
        else contacts.filter { SoftphoneRepository.matchesT9(it, digits) }.take(6)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag("dialer_screen"),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Top Line Selector + Country Code + Ask Before Calling
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box {
                    FilterChip(
                        selected = true,
                        onClick = { showCountryMenu = true },
                        label = { Text(settings.defaultCountryCode) },
                        modifier = Modifier.testTag("country_code_chip")
                    )
                    DropdownMenu(
                        expanded = showCountryMenu,
                        onDismissRequest = { showCountryMenu = false }
                    ) {
                        countryCodes.forEach { code ->
                            DropdownMenuItem(
                                text = { Text(code) },
                                onClick = {
                                    onCountryCodeSelected(code)
                                    showCountryMenu = false
                                }
                            )
                        }
                    }
                }

                if (simSlots.isEmpty()) {
                    FilterChip(
                        selected = selectedTransport == CallTransport.SIM,
                        onClick = { onSelectTransport(CallTransport.SIM, null, null) },
                        label = { Text("SIM") },
                        leadingIcon = { Icon(Icons.Rounded.SimCard, null, Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("dial_line_sim_default")
                    )
                } else {
                    simSlots.forEach { sim ->
                        FilterChip(
                            selected = selectedTransport == CallTransport.SIM && selectedSimSubId == sim.subscriptionId,
                            onClick = { onSelectTransport(CallTransport.SIM, sim.subscriptionId, null) },
                            label = { Text("SIM ${sim.slotIndex + 1} (${sim.carrierName})") },
                            leadingIcon = { Icon(Icons.Rounded.SimCard, null, Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("dial_line_sim_${sim.slotIndex}")
                        )
                    }
                }

                sipAccounts.filter { it.isEnabled }.forEach { acc ->
                    FilterChip(
                        selected = selectedTransport == CallTransport.SIP && selectedSipAccountId == acc.id,
                        onClick = { onSelectTransport(CallTransport.SIP, null, acc.id) },
                        label = { Text("SIP: ${acc.label}") },
                        leadingIcon = { Icon(Icons.Rounded.WifiCalling3, null, Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("dial_line_sip_${acc.id}")
                    )
                }
            }

            // Speed Dial or T9 Suggestions
            if (digits.isNotBlank() && t9Matches.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(t9Matches, key = { it.id }) { contact ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onSelectDigits(contact.primaryNumber) }
                                .testTag("t9_suggestion_${contact.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ContactAvatar(contact.displayName, contact.photoUri, size = 28.dp)
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = contact.displayName,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = contact.primaryNumber,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            } else if (speedDial.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(speedDial, key = { it.id }) { contact ->
                        FilterChip(
                            selected = false,
                            onClick = { onSelectDigits(contact.primaryNumber) },
                            label = { Text("#${contact.speedDialSlot} ${contact.displayName}") }
                        )
                    }
                }
            }
        }

        // Digit Display
        GlassCard(modifier = Modifier.padding(vertical = 4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (digits.isBlank()) "Enter number or T9 name" else digits,
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = if (digits.length > 13) 22.sp else 28.sp
                    ),
                    color = if (digits.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("dialer_number_display")
                )
                if (digits.isNotEmpty()) {
                    IconButton(
                        onClick = onBackspace,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .combinedClickable(
                                onClick = onBackspace,
                                onLongClick = onClearDigits
                            )
                            .testTag("dialer_backspace_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Backspace, contentDescription = "Delete digit")
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Ask before calling",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Switch(
                    checked = settings.askBeforeCalling,
                    onCheckedChange = onToggleAskBeforeCalling,
                    modifier = Modifier.testTag("dialer_ask_switch")
                )
            }
        }

        // Numeric Keypad
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            dialKeys.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    row.forEach { (digit, letters) ->
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .height(62.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .combinedClickable(
                                    onClick = { onAppendDigit(digit.first()) },
                                    onLongClick = {
                                        if (digit == "0") onAppendDigit('+')
                                    }
                                )
                                .testTag("dialpad_key_$digit"),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(18.dp)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = digit,
                                    style = MaterialTheme.typography.headlineSmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    )
                                )
                                if (letters.isNotEmpty()) {
                                    Text(
                                        text = letters,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Call Action Buttons
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = {
                    if (settings.askBeforeCalling) {
                        onPlaceCall(digits, null)
                    } else {
                        onPlaceCall(digits, selectedTransport)
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .height(54.dp)
                    .testTag("dialer_call_button"),
                shape = RoundedCornerShape(20.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (selectedTransport == CallTransport.SIP) semantic.sipAccent else semantic.emerald
                )
            ) {
                Icon(Icons.Rounded.Call, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (settings.askBeforeCalling) "Call" else "Call via ${selectedTransport.name}",
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }
    }
}
