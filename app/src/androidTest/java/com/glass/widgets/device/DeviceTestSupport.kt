package com.glass.widgets.device

import android.content.Context
import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File

/** Utilitaires communs aux tests instrumentés (exécutés sur émulateur ou téléphone). */
object DeviceTestSupport {
    val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    val context: Context get() = instrumentation.targetContext

    /** Dossier récupéré par le script ADB : /sdcard/Android/data/<paquet>/files/visual-tests/<sous-dossier>. */
    fun outDir(sub: String): File = File(context.getExternalFilesDir(null), "visual-tests/$sub").apply { mkdirs() }

    fun save(bitmap: Bitmap, sub: String, name: String): File =
        File(outDir(sub), "$name.png").also { f -> f.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } }

    fun texts(v: View, out: MutableList<String> = mutableListOf()): List<String> {
        if (v is TextView) out += v.text?.toString().orEmpty()
        if (v is ViewGroup) for (i in 0 until v.childCount) texts(v.getChildAt(i), out)
        return out
    }

    fun shell(cmd: String): String {
        val pfd = instrumentation.uiAutomation.executeShellCommand(cmd)
        return android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().readText()
    }
}
