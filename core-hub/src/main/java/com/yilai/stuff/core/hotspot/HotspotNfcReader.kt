package com.yilai.stuff.core.hotspot

import android.app.Activity
import android.content.Context
import android.nfc.NfcAdapter
import android.nfc.tech.IsoDep
import android.os.Handler
import android.os.Looper
import android.os.SystemClock

object HotspotNfcReader {
    private val main = Handler(Looper.getMainLooper())
    @Volatile
    private var lastTapMs = 0L

    fun isNfcEnabled(context: Context): Boolean =
        runCatching { NfcAdapter.getDefaultAdapter(context)?.isEnabled == true }.getOrDefault(false)

    fun enable(
        activity: Activity,
        onPayload: (HotspotNfcPayload) -> Unit,
        onError: (String) -> Unit = {}
    ): Boolean {
        val adapter = runCatching { NfcAdapter.getDefaultAdapter(activity) }.getOrNull() ?: return false
        if (!adapter.isEnabled) return false
        val flags = NfcAdapter.FLAG_READER_NFC_A or
            NfcAdapter.FLAG_READER_NFC_B or
            NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK
        return runCatching {
            adapter.enableReaderMode(
                activity,
                { tag ->
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastTapMs < 2000L) return@enableReaderMode
                    val isoDep = IsoDep.get(tag) ?: return@enableReaderMode
                    runCatching {
                        isoDep.timeout = 2000
                        isoDep.connect()
                        val resp = isoDep.transceive(HotspotNfcCodec.SELECT_AID_APDU)
                        val body = stripSwOk(resp) ?: run {
                            val second = isoDep.transceive(HotspotNfcCodec.GET_CREDS_APDU)
                            stripSwOk(second)
                        }
                        val payload = body?.let { HotspotNfcCodec.decode(it) }
                        if (payload != null) {
                            lastTapMs = SystemClock.elapsedRealtime()
                            main.post { onPayload(payload) }
                        } else {
                            main.post { onError("Host hotspot is off") }
                        }
                    }.onFailure {
                        main.post { onError("NFC read failed. Hold steady.") }
                    }.also {
                        runCatching { isoDep.close() }
                    }
                },
                flags,
                null
            )
            true
        }.getOrDefault(false)
    }

    fun disable(activity: Activity) {
        runCatching {
            NfcAdapter.getDefaultAdapter(activity)?.disableReaderMode(activity)
        }
    }

    private fun stripSwOk(resp: ByteArray): ByteArray? {
        if (resp.size < 2) return null
        val sw1 = resp[resp.size - 2]
        val sw2 = resp[resp.size - 1]
        if (sw1 != HotspotNfcCodec.SW_OK[0] || sw2 != HotspotNfcCodec.SW_OK[1]) return null
        return resp.copyOfRange(0, resp.size - 2)
    }
}
