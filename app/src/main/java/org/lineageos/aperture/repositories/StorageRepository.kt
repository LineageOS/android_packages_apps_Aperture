/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.aperture.repositories

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import org.lineageos.aperture.ext.broadcastReceiverFlow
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
     * Emits once when the collection starts and whenever the state of a storage volume may have
     * changed.
     */
    private val storageVolumeChanges: Flow<Unit> = when {
        !IS_SUPPORTED -> flowOf(Unit)

        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> callbackFlow {
            trySend(Unit)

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
        }

        // The initial emission of the receiver flow is the (missing) sticky intent
        else -> applicationContext.broadcastReceiverFlow(
            IntentFilter().apply {
                addAction(Intent.ACTION_MEDIA_MOUNTED)
                addAction(Intent.ACTION_MEDIA_UNMOUNTED)
                addAction(Intent.ACTION_MEDIA_EJECT)
                addAction(Intent.ACTION_MEDIA_REMOVED)
                addAction(Intent.ACTION_MEDIA_BAD_REMOVAL)
                addDataScheme("file")
            }
        ).map { }
    }

    /**
     * Whether a writable SD card is available.
     */
    val isSdCardAvailable = storageVolumeChanges
        .conflate()
        .map { isSdCardMounted() }
        .distinctUntilChanged()
        .flowOn(Dispatchers.IO)

    /**
     * The currently mounted and writable SD card, null if there's none. Evaluated when the
     * collection starts, whenever the state of a storage volume changes and whenever
     * [refreshRequests] emits, e.g. to update the available space.
     */
    fun sdCard(refreshRequests: Flow<Unit>) = merge(storageVolumeChanges, refreshRequests)
        .conflate()
        .map { getSdCard() }
        .flowOn(Dispatchers.IO)

    /**
     * Whether a writable SD card is mounted. Unlike [getSdCard], this doesn't access the SD card
     * itself.
     */
    fun isSdCardMounted() = findSdCardVolume() != null

    /**
     * Get the currently mounted and writable SD card, null if there's none.
     */
    fun getSdCard() = findSdCardVolume()?.let { (volume, volumeName) ->
        SdCard(volumeName, volume.availableBytes)
    }

    /**
     * Find the mounted and writable SD card, along with its MediaStore volume name.
     */
    private fun findSdCardVolume(): Pair<StorageVolume, String>? {
        if (!IS_SUPPORTED) {
            return null
        }

        return runCatching {
            val mediaStoreVolumeNames = MediaStore.getExternalVolumeNames(applicationContext)

            storageManager.storageVolumes.firstNotNullOfOrNull { volume ->
                volume.takeIf {
                    !it.isPrimary && it.isRemovable && it.state == Environment.MEDIA_MOUNTED
                }?.volumeName?.takeIf {
                    it in mediaStoreVolumeNames
                }?.let {
                    volume to it
                }
            }
        }.onFailure {
            Log.w(LOG_TAG, "Failed to get the storage volumes", it)
        }.getOrNull()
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
