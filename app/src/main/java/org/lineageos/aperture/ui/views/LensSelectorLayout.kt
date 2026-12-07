/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.aperture.ui.views

import android.content.Context
import android.icu.text.DecimalFormat
import android.icu.text.DecimalFormatSymbols
import android.util.AttributeSet
import android.view.Gravity
import android.view.LayoutInflater
import android.widget.Button
import androidx.appcompat.widget.LinearLayoutCompat
import androidx.core.content.ContextCompat
import androidx.core.view.children
import androidx.core.view.setMargins
import org.lineageos.aperture.R
import org.lineageos.aperture.ext.px
import org.lineageos.aperture.ext.smoothRotate
import org.lineageos.aperture.models.Camera
import org.lineageos.aperture.models.CameraState
import org.lineageos.aperture.models.Rotation
import java.util.Locale
import kotlin.math.absoluteValue

class LensSelectorLayout @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : LinearLayoutCompat(context, attrs, defStyleAttr) {
    private val layoutInflater by lazy { context.getSystemService(LayoutInflater::class.java) }

    private lateinit var activeCamera: Camera

    private var usesLogicalZoomRatio = false
    private var currentZoomRatio = 1.0f

    private val buttonToApproximateZoomRatio = mutableMapOf<Button, Float>()

    private val buttonToCamera = mutableMapOf<Button, Camera>()
    private val buttonToZoomRatio = mutableMapOf<Button, Float>()
    private val macroButtons = mutableSetOf<Button>()

    private var screenRotation = Rotation.ROTATION_0

    var onCameraChangeCallback: (camera: Camera) -> Unit = {}
    var onZoomRatioChangeCallback: (zoomRatio: Float) -> Unit = {}
    var onResetZoomRatioCallback: () -> Unit = {}

    fun setCamera(activeCamera: Camera, availableCameras: Collection<Camera>) {
        this.activeCamera = activeCamera

        removeAllViews()
        buttonToApproximateZoomRatio.clear()

        buttonToCamera.clear()
        buttonToZoomRatio.clear()
        macroButtons.clear()

        usesLogicalZoomRatio = activeCamera.logicalZoomRatios.size > 1

        if (usesLogicalZoomRatio) {
            for ((approximateZoomRatio, exactZoomRatio) in activeCamera.logicalZoomRatios) {
                val button = inflateButton().apply {
                    setOnClickListener {
                        if (!isSelected) {
                            buttonToZoomRatio[it]?.let(onZoomRatioChangeCallback)
                        } else {
                            onResetZoomRatioCallback()
                        }
                    }
                    text = formatZoomRatio(approximateZoomRatio)
                }

                addView(button)
                buttonToZoomRatio[button] = exactZoomRatio
                buttonToApproximateZoomRatio[button] = approximateZoomRatio
            }
        } else {
            val macroCameras = availableCameras.macroCameras()

            // Keep the macro lenses last: their intrinsic zoom ratio would otherwise place
            // them among the lenses the user selects to actually zoom.
            val sortedCameras = availableCameras.sortedWith(
                compareBy({ it in macroCameras }, { it.intrinsicZoomRatio })
            )

            for (camera in sortedCameras) {
                val isMacro = camera in macroCameras
                val button = inflateButton().apply {
                    setOnClickListener {
                        if (!isSelected) {
                            buttonToCamera[it]?.let(onCameraChangeCallback)
                        } else {
                            onResetZoomRatioCallback()
                        }
                    }
                    if (isMacro) {
                        // A tulip is the conventional macro marker in photography and
                        // stays legible at this size, where even a short word would not fit.
                        foreground = ContextCompat.getDrawable(
                            context, R.drawable.ic_lens_macro
                        )
                        foregroundGravity = Gravity.CENTER
                        contentDescription = context.getString(R.string.lens_selector_macro)
                    } else {
                        text = formatZoomRatio(camera.intrinsicZoomRatio)
                    }
                }

                addView(button)
                buttonToCamera[button] = camera
                buttonToApproximateZoomRatio[button] = camera.intrinsicZoomRatio
                if (isMacro) {
                    macroButtons.add(button)
                }
            }
        }

        updateButtonsAttributes()
    }

    fun onZoomRatioChanged(zoomRatio: Float) {
        currentZoomRatio = zoomRatio
        updateButtonsAttributes()
    }

    fun setCameraState(cameraState: CameraState) {
        children.forEach { view ->
            view.isSoundEffectsEnabled = cameraState == CameraState.IDLE
        }
    }

    fun setScreenRotation(screenRotation: Rotation) {
        this.screenRotation = screenRotation

        val rotation = screenRotation.compensationValue.toFloat()

        for (button in buttonToApproximateZoomRatio.keys) {
            button.smoothRotate(rotation)
        }
    }

    private fun inflateButton(): Button {
        val button = layoutInflater.inflate(R.layout.lens_selector_button, this, false) as Button
        return button.apply {
            layoutParams = LayoutParams(32.px, 32.px).apply {
                setMargins(5)
            }
        }
    }

    private fun updateButtonsAttributes() {
        if (usesLogicalZoomRatio) {
            buttonToZoomRatio.asSequence().let {
                val firstButton = it.first().key
                val lastButton = it.last().key

                var activeButton: Button? = null
                for ((button, exactZoomRatio) in it) {
                    if (currentZoomRatio >= exactZoomRatio) {
                        activeButton = button
                    } else if (activeButton != null) {
                        break
                    } else if (button == firstButton || button == lastButton) {
                        activeButton = button
                        break
                    }
                }

                for ((button, _) in it) {
                    updateButtonAttributes(button, button == activeButton)
                }
            }
        } else {
            for ((button, camera) in buttonToCamera) {
                updateButtonAttributes(button, camera == activeCamera)
            }
        }
    }

    @Suppress("SetTextI18n")
    private fun updateButtonAttributes(button: Button, currentCamera: Boolean) {
        button.isSelected = currentCamera
        // Macro buttons show an icon instead of a ratio: selection is conveyed by the
        // background tint alone, like it is for the other buttons.
        if (button !in macroButtons) {
            val formattedZoomRatio = formatZoomRatio(buttonToApproximateZoomRatio[button]!!)
            button.text = if (currentCamera) {
                "${formattedZoomRatio}×"
            } else {
                formattedZoomRatio
            }
        }
        button.rotation = screenRotation.compensationValue.toFloat()
    }

    /**
     * Identify the macro lenses among these cameras.
     *
     * camera2 exposes no "this lens is a macro" characteristic, but a macro lens is by
     * definition one that focuses substantially closer than the main one, so compare each
     * lens' minimum focus distance against the main camera's. The values are diopters, so
     * a higher one means a closer subject. Fixed focus lenses report `null` here and are
     * never considered macro. The main camera is the one CameraX computed the intrinsic
     * zoom ratios against, hence the one whose ratio is 1.
     */
    private fun Collection<Camera>.macroCameras(): Set<Camera> {
        val mainMinimumFocusDistance = minByOrNull {
            (it.intrinsicZoomRatio - 1f).absoluteValue
        }?.minimumFocusDistance ?: return emptySet()

        return filterTo(mutableSetOf()) { camera ->
            camera.minimumFocusDistance?.let {
                it >= mainMinimumFocusDistance * MACRO_MINIMUM_FOCUS_DISTANCE_RATIO
            } == true
        }
    }

    private fun formatZoomRatio(zoomRatio: Float): String =
        if (zoomRatio < 1f) {
            ZOOM_RATIO_FORMATTER_SUB_ONE.format(zoomRatio)
        } else {
            ZOOM_RATIO_FORMATTER.format(zoomRatio)
        }

    companion object {
        private val DECIMAL_FORMAT_SYMBOLS = DecimalFormatSymbols(Locale.US)

        private val ZOOM_RATIO_FORMATTER = DecimalFormat("0.#", DECIMAL_FORMAT_SYMBOLS)
        private val ZOOM_RATIO_FORMATTER_SUB_ONE = DecimalFormat(".#", DECIMAL_FORMAT_SYMBOLS)

        /**
         * How much closer than the main camera a lens has to focus to be treated as a macro
         * lens.
         */
        private const val MACRO_MINIMUM_FOCUS_DISTANCE_RATIO = 2f
    }
}
