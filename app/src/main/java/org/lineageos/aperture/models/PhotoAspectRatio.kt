/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.aperture.models

import androidx.annotation.StringRes
import androidx.camera.core.AspectRatio
import org.lineageos.aperture.R

enum class PhotoAspectRatio(
    val preferenceValue: String,
    val longSide: Int,
    val shortSide: Int,
    @get:StringRes val label: Int,
    val streamRatio: Int = AspectRatio.RATIO_4_3,
) {
    SQUARE("1_1", 1, 1, R.string.aspect_ratio_square),
    STANDARD("4_3", 4, 3, R.string.aspect_ratio_4_3),
    CLASSIC("3_2", 3, 2, R.string.aspect_ratio_classic),
    WIDE("16_9", 16, 9, R.string.aspect_ratio_16_9, AspectRatio.RATIO_16_9),
}
