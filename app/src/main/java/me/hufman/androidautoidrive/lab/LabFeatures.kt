package me.hufman.androidautoidrive.lab

import android.view.ViewGroup

/** Debug hooks register here; release builds keep this as a no-op. */
object LabFeatures {
    private var supportLabButton: ((ViewGroup) -> Unit)? = null

    fun registerSupportLabButton(block: (ViewGroup) -> Unit) {
        supportLabButton = block
    }

    fun attachSupportLabButton(parent: ViewGroup) {
        supportLabButton?.invoke(parent)
    }
}