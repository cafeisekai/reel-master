package io.github.cafeisekai.reelmaster

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.cafeisekai.reelmaster.kunci.Brankas
import javax.crypto.spec.SecretKeySpec
import org.junit.Before
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Dasar uji layar: Robolectric + Compose. Gambarnya ditulis ke reel/build/potret/<nama>.png. */
@RunWith(RobolectricTestRunner::class)
abstract class UjiLayar {
    @get:Rule
    val layar = createComposeRule()

    @Before
    fun siapkanReel() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences("reel_setelan", 0).edit().clear().commit()
        app.getSharedPreferences("reel_brankas", 0).edit().clear().commit()
        Reel.mulai(app, brankasUji(app))
    }

    fun pasang(isi: @Composable () -> Unit) = layar.setContent { TemaUji { Box(Modifier.fillMaxSize()) { isi() } } }

    /** Potret seluruh layar (akar pertama). Untuk dialog/lembar pakai potretSemua. */
    fun potret(nama: String) {
        layar.waitForIdle()
        layar.onRoot().captureRoboImage("build/potret/$nama.png")
    }

    /** Potret termasuk dialog dan lembar bawah (seluruh window). */
    fun potretSemua(nama: String) {
        layar.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/potret/$nama.png")
    }
}

/** Brankas tanpa Android Keystore, yang tidak ada di Robolectric. */
fun brankasUji(app: Application) = Brankas(app) { SecretKeySpec(ByteArray(32) { 7 }, "AES") }

@Composable
fun TemaUji(isi: @Composable () -> Unit) = MaterialExpressiveTheme(
    // Mendekati warna 32731.jpg.
    colorScheme = darkColorScheme(
        primary = Color(0xFFB3C5FF), onPrimary = Color(0xFF1A2C60), primaryContainer = Color(0xFF334476), onPrimaryContainer = Color(0xFFDBE1FF),
        secondaryContainer = Color(0xFF3F4659), onSecondaryContainer = Color(0xFFDCE2F9), surface = Color(0xFF121317), background = Color(0xFF121317),
        surfaceContainer = Color(0xFF1E1F23), surfaceContainerHigh = Color(0xFF292A2E), surfaceContainerHighest = Color(0xFF343539),
        onSurface = Color(0xFFE3E2E6), onSurfaceVariant = Color(0xFFC5C6D0),
    ),
) { Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.surface) { isi() } }
