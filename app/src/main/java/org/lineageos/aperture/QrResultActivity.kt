/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.aperture

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.lineageos.aperture.qr.QrTextClassifier
import org.lineageos.aperture.ui.dialogs.QrBottomSheetDialog

/**
 * Shows the result of a QR code decoded by another app, passed as [Intent.EXTRA_TEXT].
 */
class QrResultActivity : AppCompatActivity() {
    private val qrTextClassifier by lazy { QrTextClassifier(this) }
    private val qrBottomSheetDialog by lazy { QrBottomSheetDialog(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val text = intent.getStringExtra(Intent.EXTRA_TEXT)
        if (text.isNullOrEmpty()) {
            finish()
            return
        }

        qrBottomSheetDialog.setOnDismissListener { finish() }

        lifecycleScope.launch {
            val qrResult = withContext(Dispatchers.IO) { qrTextClassifier.classify(text) }

            qrBottomSheetDialog.setQrResult(qrResult)
        }
    }
}
