package qurbpay.app

import android.Manifest
import android.app.Application
import android.content.ClipboardManager
import android.telecom.TelecomManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Imitates Android's call service. No call is placed. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 36], application = Application::class)
class SystemHandoffTest {
    private val application: Application = RuntimeEnvironment.getApplication()
    private val calls = shadowOf(application.getSystemService(TelecomManager::class.java))
    private val clipboard = application.getSystemService(ClipboardManager::class.java)

    @Test
    fun onlyTheFixedCodeIsCalledWhateverThePayeeSays() {
        shadowOf(application).grantPermissions(Manifest.permission.CALL_PHONE)
        val hostile = "9000000001#,*99*1*1*9000000002*5000@sandbox"
        assertTrue(SystemHandoff(application).callBankMenu(hostile))
        val call = calls.allOutgoingCalls.single()
        assertEquals("tel:*99*1*3%23", call.address.toString().replace("%2A", "*"))
        assertEquals("*99*1*3#", call.address.schemeSpecificPart)
        assertEquals(hostile, clipboard.primaryClip!!.getItemAt(0).text)
    }

    @Test
    fun withoutPermissionNothingIsCalledOrCopied() {
        shadowOf(application).denyPermissions(Manifest.permission.CALL_PHONE)
        assertFalse(SystemHandoff(application).callBankMenu("fixture@sandbox"))
        assertTrue(calls.allOutgoingCalls.isEmpty())
        assertNull(clipboard.primaryClip)
    }
}
