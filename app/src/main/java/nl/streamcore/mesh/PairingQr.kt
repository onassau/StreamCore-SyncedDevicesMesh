package nl.streamcore.mesh

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.BitMatrix
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/** QR is simply a local presentation of the existing signed invitation, never a trust grant. */
internal object PairingQr {
    private const val PREFIX = "SCM1:"
    const val SIZE = 512
    const val MAX_PIXELS = 2_000_000

    fun encode(invitation: String, now: Long): BitMatrix = encode(PairingOffer(invitation), now)
    fun encode(offer: PairingOffer, now: Long): BitMatrix {
        PairingCodec.decode(offer.invitation, now)
        return QRCodeWriter().encode(PairingLink.text(offer), BarcodeFormat.QR_CODE, SIZE, SIZE,
            mapOf(EncodeHintType.MARGIN to 4, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M))
    }

    fun invitation(text: String, now: Long): String {
        require(text.length in (PREFIX.length + 1)..(PREFIX.length + 1024) && text.startsWith(PREFIX))
        val value = text.removePrefix(PREFIX)
        PairingCodec.decode(value, now)
        return value
    }

    fun scan(luma: ByteArray, width: Int, height: Int, now: Long): String? = scanOffer(luma, width, height, now)?.invitation
    fun scanOffer(luma: ByteArray, width: Int, height: Int, now: Long): PairingOffer? {
        if (width <= 0 || height <= 0 || width.toLong() * height > MAX_PIXELS ||
            luma.size.toLong() != width.toLong() * height) return null
        return runCatching {
            val source = PlanarYUVLuminanceSource(luma, width, height, 0, 0, width, height, false)
            val bitmap = BinaryBitmap(HybridBinarizer(source))
            // The finder-pattern detector can miss some otherwise clean generated codes.
            // Try a more exhaustive search, then the aligned-symbol path for screen captures.
            val decoded = runCatching { QRCodeReader().decode(bitmap) }.getOrNull()
                ?: runCatching { QRCodeReader().decode(bitmap, mapOf(DecodeHintType.TRY_HARDER to true)) }.getOrNull()
                ?: QRCodeReader().decode(bitmap, mapOf(DecodeHintType.PURE_BARCODE to true))
            PairingLink.parse(decoded.text, now)
        }.getOrNull()
    }
}
