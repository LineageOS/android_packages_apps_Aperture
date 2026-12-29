/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.aperture.models

/**
 * Exposure time kept by the auto-exposure routine.
 *
 * @param exposureTimeNs The exposure time in nanoseconds, or null to let
 *   the auto-exposure routine pick it.
 */
enum class ShutterSpeed(val exposureTimeNs: Long?) {
    AUTO(null),
    S_1_30(33_333_333L),
    S_1_15(66_666_667L),
    S_1_10(100_000_000L),
}
