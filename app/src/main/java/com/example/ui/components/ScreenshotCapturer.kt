package com.example.ui.components

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.R
import java.io.File
import java.io.FileOutputStream

/**
 * Captures the current window — including the live OpenGL ES scene — as a PNG,
 * saves it into the app cache and opens the system share sheet.
 *
 * Uses PixelCopy (API 26+) which is the only reliable way to grab a
 * SurfaceView/GLSurfaceView frame from the window.
 */
object ScreenshotCapturer {

    fun captureAndShare(activity: Activity) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            Toast.makeText(activity, R.string.screenshot_unsupported, Toast.LENGTH_LONG).show()
            return
        }
        val window = activity.window
        val decor = window.decorView
        val width = decor.width
        val height = decor.height
        if (width <= 0 || height <= 0) {
            Toast.makeText(activity, R.string.screenshot_failed, Toast.LENGTH_LONG).show()
            return
        }

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        PixelCopy.request(
            window,
            bitmap,
            { result ->
                if (result != PixelCopy.SUCCESS) {
                    bitmap.recycle()
                    Toast.makeText(activity, R.string.screenshot_failed, Toast.LENGTH_LONG).show()
                } else {
                    try {
                        val dir = File(activity.cacheDir, "screenshots").apply { mkdirs() }
                        val file = File(dir, "enginepreview-${System.currentTimeMillis()}.png")
                        FileOutputStream(file).use { out ->
                            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                        }
                        val uri = FileProvider.getUriForFile(
                            activity,
                            activity.packageName + ".update.provider",
                            file
                        )
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "image/png"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        Toast.makeText(activity, R.string.screenshot_saved, Toast.LENGTH_LONG).show()
                        activity.startActivity(Intent.createChooser(send, null))
                    } catch (e: Exception) {
                        Toast.makeText(activity, R.string.screenshot_failed, Toast.LENGTH_LONG).show()
                    } finally {
                        bitmap.recycle()
                    }
                }
            },
            Handler(Looper.getMainLooper())
        )
    }
}
