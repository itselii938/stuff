package com.eli.hotspot

import android.content.Intent
import android.nfc.cardemulation.HostApduService
import android.os.Bundle
import com.yilai.stuff.core.hotspot.HotspotActiveSession
import com.yilai.stuff.core.hotspot.HotspotNfcCodec

class HotspotNfcHceService : HostApduService() {
    override fun processCommandApdu(commandApdu: ByteArray?, extras: Bundle?): ByteArray {
        if (commandApdu == null) return HotspotNfcCodec.SW_NOT_FOUND
        if (HotspotNfcCodec.isSelectAid(commandApdu) || HotspotNfcCodec.isGetCreds(commandApdu)) {
            val payload = HotspotActiveSession.get(this) ?: return HotspotNfcCodec.SW_NOT_FOUND
            runCatching {
                sendBroadcast(
                    Intent(HotspotNfcCodec.ACTION_NFC_SHARED).setPackage(packageName)
                )
            }
            return HotspotNfcCodec.encode(payload) + HotspotNfcCodec.SW_OK
        }
        return HotspotNfcCodec.SW_NOT_FOUND
    }

    override fun onDeactivated(reason: Int) = Unit
}
