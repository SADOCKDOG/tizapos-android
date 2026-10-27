package es.laterraza.tpv.ui.core.gestion

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

/** El QR de emparejamiento, en blanco y negro, del tamaño que pida [modifier]. */
@Composable
fun QrImagen(texto: String, modifier: Modifier = Modifier) {
    val imagen = remember(texto) {
        val m = QRCodeWriter().encode(texto, BarcodeFormat.QR_CODE, 512, 512, mapOf(EncodeHintType.MARGIN to 1))
        val pixeles = IntArray(m.width * m.height) { i -> if (m[i % m.width, i / m.width]) android.graphics.Color.BLACK else android.graphics.Color.WHITE }
        Bitmap.createBitmap(pixeles, m.width, m.height, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
    Image(imagen, contentDescription = "Código QR para emparejar una comandera", modifier = modifier, filterQuality = FilterQuality.None)
}
