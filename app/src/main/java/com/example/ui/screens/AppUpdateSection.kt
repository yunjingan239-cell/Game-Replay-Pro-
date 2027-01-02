package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.BuildConfig
import com.example.ui.components.SectionHeading
import com.example.ui.theme.Accent
import com.example.ui.theme.AccentTint
import com.example.ui.theme.PureWhite
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextTitle
import com.example.update.UpdateState
import com.example.update.UpdateViewModel
import java.util.Locale

private fun Context.canInstallUpdates() =
    Build.VERSION.SDK_INT < 26 || packageManager.canRequestPackageInstalls()

@Composable
internal fun AppUpdateSection(updater: UpdateViewModel = viewModel()) {
    val state by updater.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    fun message(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

    fun openInstaller() {
        val ready = updater.state.value as? UpdateState.Ready ?: return
        if (!ready.file.isFile) {
            message("安装包已被系统清理，请重新下载")
            updater.dismiss()
            return
        }
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", ready.file)
            context.startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
        }.onFailure { message("无法打开系统安装程序，请检查设备限制") }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (context.canInstallUpdates()) openInstaller() else message("未允许安装，稍后可重新尝试")
    }

    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f)) {
            SectionHeading("应用更新", Icons.Default.SystemUpdate, "当前版本 v${BuildConfig.VERSION_NAME}")
        }
        Button(
            onClick = updater::check,
            colors = ButtonDefaults.buttonColors(containerColor = AccentTint, contentColor = Accent),
            modifier = Modifier.testTag("check_for_updates")
        ) { Text("检查更新") }
    }

    val current = state
    val title = when (current) {
        UpdateState.Idle -> return
        UpdateState.Checking -> "正在检查更新"
        UpdateState.Current -> "已是最新版本"
        is UpdateState.Available -> "发现新版本 v${current.release.version}"
        is UpdateState.Downloading -> if (current.percent == 100) "正在校验安装包" else "正在下载更新"
        is UpdateState.Ready -> "安装包已就绪"
        is UpdateState.Error -> "更新未完成"
    }
    AlertDialog(
        onDismissRequest = updater::dismiss,
        containerColor = PureWhite,
        title = { Text(title, color = TextTitle) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (current) {
                    UpdateState.Idle -> Unit
                    UpdateState.Checking -> LinearProgressIndicator(Modifier.fillMaxWidth(), color = Accent)
                    UpdateState.Current -> Text("当前版本 v${BuildConfig.VERSION_NAME}，暂无可用更新。", color = TextBody)
                    is UpdateState.Available -> {
                        val size = current.release.size?.let { String.format(Locale.US, "  ·  %.1f MB", it / 1048576.0) }.orEmpty()
                        Text("GitHub 官方仓库$size", color = TextBody)
                        Text(current.release.notes.ifBlank { "下载后将校验安装包，安装时需你确认。" }, color = TextBody)
                    }
                    is UpdateState.Downloading -> {
                        val percent = current.percent
                        if (percent == null) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Accent)
                        else {
                            LinearProgressIndicator({ percent / 100f }, Modifier.fillMaxWidth(), color = Accent)
                            Text("$percent%", color = TextBody)
                        }
                    }
                    is UpdateState.Ready -> Text(
                        "v${current.release.version} 已通过校验。" + if (context.canInstallUpdates()) "请在系统安装界面确认更新。"
                        else "请在系统设置中允许本应用安装更新，返回后确认安装。",
                        color = TextBody
                    )
                    is UpdateState.Error -> Text(current.message, color = TextBody)
                }
            }
        },
        confirmButton = {
            when (current) {
                is UpdateState.Available -> TextButton({ updater.download(current.release) }) { Text("下载更新", color = Accent) }
                is UpdateState.Error -> TextButton(updater::check) { Text("重新检查", color = Accent) }
                is UpdateState.Ready -> TextButton({
                    if (context.canInstallUpdates()) openInstaller()
                    else runCatching {
                        permission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
                    }.onFailure { message("请在系统设置中允许本应用安装未知应用") }
                }) { Text(if (context.canInstallUpdates()) "安装更新" else "去授权", color = Accent) }
                UpdateState.Current -> TextButton(updater::dismiss) { Text("知道了", color = Accent) }
                else -> Unit
            }
        },
        dismissButton = {
            if (current != UpdateState.Current) TextButton(updater::dismiss) {
                Text(if (current is UpdateState.Available || current is UpdateState.Ready) "稍后" else "取消", color = TextBody)
            }
        }
    )
}
