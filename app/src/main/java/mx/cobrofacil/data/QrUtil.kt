package mx.cobrofacil.data
import android.graphics.Bitmap
import com.google.zxing.*
import com.google.zxing.qrcode.QRCodeWriter

fun qrBitmap(text: String, size: Int = 700): Bitmap {
    val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.MARGIN to 1))
    return Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565).also { b ->
        for (x in 0 until size) for (y in 0 until size) b.setPixel(x, y, if (m[x, y]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt())
    }
}