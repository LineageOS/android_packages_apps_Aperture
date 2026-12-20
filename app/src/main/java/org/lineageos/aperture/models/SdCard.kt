/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.aperture.models

/**
 * A mounted and writable SD card.
 *
 * @param volumeName The MediaStore volume name
 * @param availableBytes The available space in bytes, null if unknown
 */
data class SdCard(
    val volumeName: String,
    val availableBytes: Long?,
) {
    /**
     * Whether there's enough space left to store new media.
     */
    val hasEnoughSpace = availableBytes == null || availableBytes >= MIN_AVAILABLE_BYTES

    /**
     * The maximum size in bytes of a video stored on this SD card. CameraX only monitors the
     * available space of the primary storage, and files on FAT32 can't be bigger than 4 GiB. Apps
     * can't get to know the file system being used, so always assume FAT32.
     */
    val videoFileSizeLimit = availableBytes
        ?.let { (it - RESERVED_BYTES).coerceIn(1, FAT32_MAX_FILE_SIZE_BYTES) }
        ?: FAT32_MAX_FILE_SIZE_BYTES

    companion object {
        private const val FAT32_MAX_FILE_SIZE_BYTES = 4L * 1024 * 1024 * 1024 - 1
        private const val RESERVED_BYTES = 50L * 1024 * 1024
        private const val MIN_AVAILABLE_BYTES = 2 * RESERVED_BYTES
    }
}
