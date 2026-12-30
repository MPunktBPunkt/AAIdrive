package me.hufman.androidautoidrive.lab

import android.content.Context
import android.content.Intent
import android.view.ViewGroup
import android.widget.Button
import me.hufman.androidautoidrive.R

object LabFeaturesBootstrap {
    private var sasCapture: SasWireLabCapture? = null
    private var diagnosticsCapture: LabDiagnosticsCapture? = null

    fun sasCapture(context: Context): SasWireLabCapture {
        val existing = sasCapture
        if (existing != null) {
            return existing
        }
        return SasWireLabCapture(context).also {
            sasCapture = it
            me.hufman.androidautoidrive.security.SasWireLog.labCapture = it
        }
    }

    fun diagnosticsCapture(context: Context): LabDiagnosticsCapture {
        val existing = diagnosticsCapture
        if (existing != null) {
            return existing
        }
        return LabDiagnosticsCapture(context).also { diagnosticsCapture = it }
    }

    fun init(context: Context) {
        val app = context.applicationContext
        val diagnostics = diagnosticsCapture(app)
        LabRemotingLog.journal = diagnostics
        LabConnectionHooks.wrapClient = LabRemotingProxy::wrapClient
        LabConnectionHooks.wrapServer = LabRemotingServerProxy::wrapServer
        LabConnectionHooks.unwrapServer = LabRemotingServerProxy::unwrap
        sasCapture(app)
        LabFeatures.registerSupportLabButton { parent ->
            val button = Button(parent.context).apply {
                text = parent.context.getString(R.string.btn_lab_ssh_update)
                setOnClickListener {
                    parent.context.startActivity(Intent(parent.context, LabUpdateActivity::class.java))
                }
            }
            val margin = parent.context.resources.getDimensionPixelSize(
                me.hufman.androidautoidrive.R.dimen.pane_vertical_margin,
            )
            val layoutParams = ViewGroup.MarginLayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = margin
                bottomMargin = margin
            }
            button.layoutParams = layoutParams
            parent.addView(button, 0)
        }
    }
}