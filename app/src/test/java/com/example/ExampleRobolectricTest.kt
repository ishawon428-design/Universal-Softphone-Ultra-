package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.BackupManager
import com.example.data.local.CallLogEntity
import com.example.data.local.ContactEntity
import com.example.data.local.SipAccountEntity
import com.example.data.local.SoftphoneDatabase
import com.example.data.local.SpamRuleEntity
import com.example.data.local.UserSettings
import com.example.security.KeystoreCryptoManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `read app name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Universal Softphone", context.getString(R.string.app_name))
    }

    @Test
    fun `room database persists sip accounts contacts and call logs`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, SoftphoneDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        val sipId = db.sipAccountDao().insert(
            SipAccountEntity(
                label = "Corp PBX",
                username = "204",
                domain = "sip.corp.local",
                isDefault = true
            )
        )
        assertTrue(sipId > 0L)
        val savedAccounts = db.sipAccountDao().observeAll().first()
        assertEquals(1, savedAccounts.size)
        assertEquals("Corp PBX", savedAccounts.first().label)

        db.contactDao().insert(
            ContactEntity(
                displayName = "Operations Desk",
                primaryNumber = "+15550109988",
                normalizedNumber = "+15550109988",
                isFavorite = true
            )
        )
        val favs = db.contactDao().observeFavorites().first()
        assertEquals(1, favs.size)

        db.callLogDao().insert(
            CallLogEntity(
                number = "+15550109988",
                normalizedNumber = "+15550109988",
                contactName = "Operations Desk",
                durationSeconds = 95
            )
        )
        assertEquals(1, db.callLogDao().observeAll().first().size)
        db.close()
    }

    @Test
    fun `pbkdf2 pin and encrypted backup exclude plaintext passwords`() {
        val crypto = KeystoreCryptoManager()
        val (hash, salt) = crypto.hashPin("4829")
        assertTrue(crypto.verifyPin("4829", hash, salt))
        assertFalse(crypto.verifyPin("0000", hash, salt))

        val backupManager = BackupManager(crypto)
        val encrypted = backupManager.createEncryptedBackup(
            passphrase = "StrongArchivePassword!",
            settings = UserSettings(displayName = "Alex"),
            sipAccounts = listOf(
                SipAccountEntity(
                    label = "Home SIP",
                    username = "alex",
                    domain = "sip.example.org",
                    encryptedPassword = "cipher-blob-never-exported"
                )
            ),
            contacts = emptyList(),
            spamRules = listOf(SpamRuleEntity(pattern = "1800", label = "Telemarketer"))
        )
        assertFalse(encrypted.contains("cipher-blob-never-exported"))
        val restored = backupManager.decryptAndValidateBackup(encrypted, "StrongArchivePassword!")
        assertEquals("Alex", restored.displayName)
        assertEquals(1, restored.sipAccounts.size)
        assertTrue(restored.sipAccounts.first().passwordOmitted)
        assertEquals(1, restored.spamRules.size)
    }

    @Test
    fun `cuj navigate tabs and dial digits on smart dialer`() {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_tab_dialer").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dialer_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("dialpad_key_5").performClick()
        composeRule.onNodeWithTag("dialpad_key_5").performClick()
        composeRule.onNodeWithTag("dialpad_key_5").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dialer_number_display").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_tab_contacts").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("contacts_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_tab_recents").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("recents_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_tab_profile").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("profile_screen").assertIsDisplayed()
    }
}
