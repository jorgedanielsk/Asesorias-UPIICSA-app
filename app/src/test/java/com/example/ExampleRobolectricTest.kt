package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.media.ProfilePhotoHelper
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Asesorías UPIICSA", appName)
  }

  @Test
  fun `profile photo helper creates camera uri and compresses image uri to data uri`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()

    val cameraUri = ProfilePhotoHelper.createTempCameraImageUri(context)
    assertEquals("content", cameraUri.scheme)
    assertTrue(cameraUri.authority?.endsWith(".fileprovider") == true)

    val tempFile = File(context.cacheDir, "test_avatar_source.jpg")
    val sourceBitmap = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888)
    sourceBitmap.eraseColor(Color.rgb(122, 18, 45))
    FileOutputStream(tempFile).use { out ->
      assertTrue(sourceBitmap.compress(Bitmap.CompressFormat.JPEG, 90, out))
    }
    sourceBitmap.recycle()

    val result = ProfilePhotoHelper.compressUriToDataUri(context, Uri.fromFile(tempFile))
    assertTrue("Expected success but got: ${result.exceptionOrNull()}", result.isSuccess)
    val dataUri = result.getOrThrow()
    assertTrue(dataUri.startsWith("data:image/jpeg;base64,"))

    val decoded = ProfilePhotoHelper.loadAvatarBitmap(dataUri)
    assertNotNull(decoded)
    assertEquals(decoded!!.width, decoded.height)
    assertTrue(decoded.width in 1..320)
  }
}
