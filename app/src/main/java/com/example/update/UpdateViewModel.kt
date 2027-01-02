package com.example.update

import android.app.Application
import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

internal sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object Current : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Downloading(val percent: Int? = null) : UpdateState
    data class Ready(val release: Release, val file: File) : UpdateState
    data class Error(val message: String) : UpdateState
}

@Suppress("DEPRECATION")
internal fun verifyPackage(context: Context, apk: File, expectedVersion: String) {
    val pm = context.packageManager
    val modern = Build.VERSION.SDK_INT >= 28
    val flags = if (modern) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
    val installed = pm.getPackageInfo(context.packageName, flags)
    val candidate = pm.getPackageArchiveInfo(apk.absolutePath, flags)
        ?: throw UpdateError("无法读取安装包，请重新下载")
    if (candidate.packageName != context.packageName || candidate.versionName != expectedVersion ||
        PackageInfoCompat.getLongVersionCode(candidate) <= PackageInfoCompat.getLongVersionCode(installed)
    ) throw UpdateError("安装包与当前应用或目标版本不匹配")

    fun signers(info: PackageInfo) = if (Build.VERSION.SDK_INT >= 28) {
        info.signingInfo?.apkContentsSigners?.toSet()
    } else {
        info.signatures?.toSet()
    }
    val trusted = signers(installed)
    if (trusted.isNullOrEmpty() || signers(candidate) != trusted) {
        throw UpdateError("安装包签名与当前应用不同，已停止安装")
    }
}

internal class UpdateViewModel(application: Application) : AndroidViewModel(application) {
    private val updates by lazy { GitHubUpdates() }
    private val mutableState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state = mutableState.asStateFlow()
    private var task: Job? = null

    fun dismiss() {
        task?.cancel()
        mutableState.value = UpdateState.Idle
    }

    fun check() = start(UpdateState.Checking) {
        val release = updates.check(BuildConfig.VERSION_NAME)
        if (release == null) UpdateState.Current else UpdateState.Available(release)
    }

    fun download(release: Release) = start(UpdateState.Downloading()) {
        val context = getApplication<Application>()
        val directory = File(context.cacheDir, "app_updates")
        if (!directory.isDirectory && !directory.mkdirs()) throw UpdateError("无法创建更新目录")
        if (release.size != null && directory.usableSpace < release.size) throw UpdateError("存储空间不足")
        val temp = File.createTempFile("download-", ".apk", directory)
        try {
            val downloadContext = currentCoroutineContext()
            updates.download(release, temp) { percent ->
                mutableState.update { if (downloadContext.isActive) UpdateState.Downloading(percent) else it }
            }
            verifyPackage(context, temp, release.version)
            downloadContext.ensureActive()
            val apk = File(directory, "update.apk")
            if (!temp.renameTo(apk)) throw UpdateError("无法保存安装包，请检查存储空间")
            UpdateState.Ready(release, apk)
        } finally {
            if (temp.exists()) temp.delete()
        }
    }

    private fun start(initial: UpdateState, operation: suspend () -> UpdateState) {
        task?.cancel()
        mutableState.value = initial
        task = viewModelScope.launch {
            mutableState.value = try {
                withContext(Dispatchers.IO) { operation() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: UpdateError) {
                UpdateState.Error(e.message.orEmpty())
            } catch (_: IOException) {
                UpdateState.Error(if (initial == UpdateState.Checking) "无法连接 GitHub，请检查网络后重试"
                    else "下载失败，请检查网络和存储空间后重试")
            } catch (_: Exception) {
                UpdateState.Error("无法完成更新，请稍后重试")
            }
        }
    }
}
