package com.vibelocal.app.ui.info

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vibelocal.app.R
import androidx.compose.material3.MaterialTheme
import com.vibelocal.app.ui.common.SectionCard


/**
 * About this app: version, what it does, and links. Everything runs
 * on-device; nothing here phones home.
 */
@Composable
fun AppInfoScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val version = remember {
        runCatching {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    android.content.pm.PackageManager.PackageInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            val name = info.versionName ?: "?"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                "$name (${info.longVersionCode})"
            } else {
                @Suppress("DEPRECATION")
                "$name (${info.versionCode})"
            }
        }.getOrDefault("?")
    }

    fun openUrl(url: String) {
        val uri = Uri.parse(url)
        runCatching {
            CustomTabsIntent.Builder().build().launchUrl(context, uri)
        }.onFailure {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, uri))
            }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                text = stringResource(R.string.info_title),
                style = MaterialTheme.typography.titleMedium,
            )
        }
        item {
            SectionCard(title = stringResource(R.string.info_version_title)) {
                Text(stringResource(R.string.info_version, version))
                Text(
                    text = stringResource(R.string.info_about),
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
        item {
            SectionCard(title = stringResource(R.string.info_links_title)) {
                Column {
                    TextButton(onClick = { openUrl(REPO_URL) }) {
                        Text(stringResource(R.string.info_link_repo))
                    }
                    TextButton(onClick = { openUrl(HF_URL) }) {
                        Text(stringResource(R.string.info_link_hf))
                    }
                    TextButton(onClick = { openUrl(LLAMA_URL) }) {
                        Text(stringResource(R.string.info_link_llama))
                    }
                }
            }
        }
        item {
            SectionCard(title = stringResource(R.string.info_license_title)) {
                Text(stringResource(R.string.info_license))
            }
        }
    }
}

private const val REPO_URL = "https://github.com/ChukarAI/Vibe_Local"
private const val HF_URL = "https://huggingface.co/"
private const val LLAMA_URL = "https://github.com/ggml-org/llama.cpp"
