/*
 * Copyright (c) 2026 DuckDuckGo
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.duckduckgo.duckchat.impl.ui.nativeinput.attachment

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.net.Uri
import android.util.Base64
import androidx.core.graphics.scale
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ImageAttachmentProcessorTest {

    private val contentResolver: ContentResolver = mock()
    private val context: Context = mock { on { contentResolver } doReturn contentResolver }
    private val appBuildConfig: AppBuildConfig = mock { on { sdkInt } doReturn 34 }

    private val testee = ImageAttachmentProcessor(context, appBuildConfig)

    @Test
    fun whenLargePhotoPickedThenItIsDecodedSmallerAndResizedToTheSameSizeAsAFullDecode() {
        val jpeg = image(2100, 1400, Bitmap.CompressFormat.JPEG)
        val uri = givenPicked(jpeg, "image/jpeg")

        val attachment = testee.process(uri)!!

        val fullDecode = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size).scale(512, 341)
        assertEquals(fullDecode.width, attachment.bitmap.width)
        assertEquals(fullDecode.height, attachment.bitmap.height)
        assertEquals("jpeg", attachment.format)
        assertEquals(512, attachment.decodedBase64().width)
    }

    @Test
    fun whenSmallPhotoPickedThenItKeepsItsSize() {
        val uri = givenPicked(image(300, 200, Bitmap.CompressFormat.PNG), "image/png")

        val attachment = testee.process(uri)!!

        assertEquals(300, attachment.bitmap.width)
        assertEquals(200, attachment.bitmap.height)
        assertEquals("png", attachment.format)
    }

    @Test
    fun whenPhotoHasNoContentTypeThenItsHeaderDecidesTheFormat() {
        val uri = givenPicked(image(40, 40, Bitmap.CompressFormat.WEBP), contentType = null)

        assertEquals("webp", testee.process(uri)!!.format)
    }

    @Test
    fun whenPhotoHasExifRotationThenAttachmentIsUpright() {
        val uri = givenPicked(jpegWithExifOrientation(40, 20, ExifInterface.ORIENTATION_ROTATE_90), "image/jpeg")

        val attachment = testee.process(uri)!!

        assertEquals(20, attachment.bitmap.width)
        assertEquals(40, attachment.bitmap.height)
    }

    @Test
    fun whenPhotoCannotBeReadThenNull() {
        val uri = Uri.parse("content://photos/1")
        whenever(contentResolver.openInputStream(uri)).thenReturn(null)

        assertNull(testee.process(uri))
    }

    @Test
    fun whenBytesAreAnImageThenItIsResizedInItsOwnFormat() {
        val attachment = testee.process(image(1024, 2048, Bitmap.CompressFormat.JPEG), MAX_PIXELS)!!

        assertEquals(256, attachment.bitmap.width)
        assertEquals(512, attachment.bitmap.height)
        assertEquals("jpeg", attachment.format)
    }

    @Test
    fun whenBytesAreNotAnImageThenNull() {
        assertNull(testee.process("<html></html>".toByteArray(), MAX_PIXELS))
    }

    @Test
    fun whenBytesHaveMorePixelsThanTheCapThenNull() {
        assertNull(testee.process(image(100, 100, Bitmap.CompressFormat.PNG), maxPixels = 9_999))
    }

    @Test
    fun whenBytesHaveExactlyTheCappedPixelsThenTheyAreProcessed() {
        assertNotNull(testee.process(image(100, 100, Bitmap.CompressFormat.PNG), maxPixels = 10_000))
    }

    private fun givenPicked(bytes: ByteArray, contentType: String?): Uri {
        val uri = Uri.parse("content://photos/1")
        whenever(contentResolver.getType(uri)).thenReturn(contentType)
        whenever(contentResolver.openInputStream(uri)).thenAnswer { ByteArrayInputStream(bytes) }
        return uri
    }

    private fun image(width: Int, height: Int, format: Bitmap.CompressFormat): ByteArray = ByteArrayOutputStream().also {
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).compress(format, 90, it)
    }.toByteArray()

    private fun jpegWithExifOrientation(width: Int, height: Int, orientation: Int): ByteArray {
        val file = File.createTempFile("photo", ".jpg").apply { deleteOnExit() }
        file.writeBytes(image(width, height, Bitmap.CompressFormat.JPEG))
        ExifInterface(file.absolutePath).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString())
            saveAttributes()
        }
        return file.readBytes()
    }

    private fun ImageAttachment.decodedBase64(): Bitmap {
        val bytes = Base64.decode(base64Data, Base64.DEFAULT)
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }

    private companion object {
        const val MAX_PIXELS = 50_000_000L
    }
}
