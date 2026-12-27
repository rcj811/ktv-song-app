package com.example.data.local.system

import android.content.Context
import com.example.domain.repository.UpdateInfo
import com.example.domain.repository.UpdateRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** 目前由使用者自行下載新版 APK，這裡只回報現在的版本。 */
@Singleton
class UpdateRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context
) : UpdateRepository {
    override suspend fun checkForUpdate(): UpdateInfo? {
        val version = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "1.0.0"
        return UpdateInfo(
            currentVersion = version,
            latestVersion = version,
            isUpdateAvailable = false,
            updateUrl = "https://github.com/rcj811/ktv-song-app/releases/latest"
        )
    }
}
