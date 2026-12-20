package com.mistpulse

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import java.io.File

/** A native software canvas avoids PixelCopy's frame callback, unavailable on a headless JVM. */
internal fun Activity.renderScreen(name: String) {
    val root = findViewById<View>(android.R.id.content)
    check(root.width > 0 && root.height > 0)
    val frame = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
    root.draw(Canvas(frame))
    val folder = File("build/reports/screens").apply { mkdirs() }
    File(folder, "$name.png").outputStream().use { frame.compress(Bitmap.CompressFormat.PNG, 100, it) }
    frame.recycle()
}
