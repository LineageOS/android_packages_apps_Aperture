/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.aperture.repositories

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import android.provider.MediaStore
import android.util.Log
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.annotation.RequiresApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import org.lineageos.aperture.models.SdCard
import java.io.File
import java.util.Locale

/**
 * Storage volumes repository.
 */
class StorageRepository(context: Context) {
    private val applicationContext = context.applicationContext

    private val storageManager = applicationContext.getSystemService(StorageManager::class.java)

    /**
     * Whether a writable SD card is available. Before Android 12 changes are not observed, the
     * state is only evaluated when the collection starts.
     */
    val isSdCardAvailable = callbackFlow {
        trySend(Unit)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val callback = object : StorageManager.StorageVolumeCallback() {
                override fun onStateChanged(volume: StorageVolume) {
                    trySend(Unit)
                }
            }

            storageManager.registerStorageVolumeCallback(
                Dispatchers.IO.asExecutor(), callback
            )

            // Don't miss changes happened before the registration
            trySend(Unit)

            awaitClose {
                storageManager.unregisterStorageVolumeCallback(callback)
            }
        } else {
            awaitClose()
        }
    }
        .conflate()
        .map { getSdCard() != null }
        .distinctUntilChanged()
        .flowOn(Dispatchers.IO)

    /**
     * Get the currently mounted and writable SD card, null if there's none.
     */
    fun getSdCard(): SdCard? {
        if (!IS_SUPPORTED) {
            return null
        }

        val mediaStoreVolumeNames = MediaStore.getExternalVolumeNames(applicationContext)

        return storageManager.storageVolumes.firstNotNullOfOrNull { volume ->
            volume.takeIf {
                !it.isPrimary && it.isRemovable && it.state == Environment.MEDIA_MOUNTED
            }?.volumeName?.takeIf {
                it in mediaStoreVolumeNames
            }?.let {
                SdCard(it, volume.availableBytes)
            }
        }
    }

    @get:RequiresApi(Build.VERSION_CODES.Q)
    private val StorageVolume.volumeName
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            mediaStoreVolumeName
        } else {
            uuid?.lowercase(Locale.ROOT)
        }

    private val StorageVolume.availableBytes: Long?
        get() {
            val directory = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                directory
            } else {
                uuid?.let { File("/storage", it) }
            } ?: return null

            return runCatching {
                StatFs(directory.path).availableBytes
            }.onFailure {
                Log.w(LOG_TAG, "Failed to get the available space of the SD card", it)
            }.getOrNull()
        }

    companion object {
        private val LOG_TAG = StorageRepository::class.simpleName!!

        /**
         * MediaStore only supports selecting a storage volume since Android 10.
         */
        @get:ChecksSdkIntAtLeast(api = Build.VERSION_CODES.Q)
        val IS_SUPPORTED = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
    }
}
