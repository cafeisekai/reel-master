package com.kerneldroid.karchiver.text.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kerneldroid.karchiver.text.api.KArchiverTextRuntime
import com.kerneldroid.karchiver.text.api.LaunchTokenStore
import com.kerneldroid.karchiver.text.api.OwnProviderLaunchRegistry
import com.kerneldroid.karchiver.text.api.PendingArchiveAuthStore
import com.kerneldroid.karchiver.text.api.TextDocumentSource
import com.kerneldroid.karchiver.text.api.TextSessionStore
import com.kerneldroid.karchiver.text.theme.KArchiverTextTheme

class KArchiverTextActivity : ComponentActivity() {

    private var initialSessionKey: String? = null
    private var viewModelRef: KArchiverTextViewModel? = null

    override fun attachBaseContext(newBase: Context) {
        val wrapped = KArchiverTextRuntime.localeContextWrapper?.invoke(newBase) ?: newBase
        super.attachBaseContext(wrapped)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        WindowCompat.enableEdgeToEdge(window)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        super.onCreate(savedInstanceState)

        val viewModel = ViewModelProvider(this)[KArchiverTextViewModel::class.java]
        viewModelRef = viewModel
        initialSessionKey = savedInstanceState?.getString(KEY_SESSION_KEY)
            ?: viewModel.resolvedSource?.sessionKey

        if (viewModel.resolvedSource == null) {
            val resolved = resolveSource(intent, initialSessionKey)
            viewModel.resolvedSource = resolved
            if (resolved is TextDocumentSource.ArchiveEntry) {
                viewModel.setInitialPassword(PendingArchiveAuthStore.take(resolved.sessionKey))
            }
        }

        val initialSource = viewModel.resolvedSource
        if (initialSource != null) {
            initialSessionKey = initialSource.sessionKey
        }
        setResult(if (viewModel.archiveSaved) Activity.RESULT_OK else Activity.RESULT_CANCELED)
        setContent {
            val appearance by KArchiverTextRuntime.appearanceFlow.collectAsStateWithLifecycle()
            KArchiverTextTheme(appearance = appearance) {
                KArchiverTextScreen(
                    initialSource = initialSource,
                    viewModel = viewModel,
                    onArchiveSaved = {
                        viewModel.archiveSaved = true
                        setResult(Activity.RESULT_OK)
                    },
                    onExit = { finish() }
                )
            }
        }
    }

    override fun finish() {
        if (viewModelRef?.archiveSaved == true) {
            setResult(Activity.RESULT_OK)
        }
        super.finish()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val keyToSave = viewModelRef?.resolvedSource?.sessionKey ?: initialSessionKey
        keyToSave?.let { outState.putString(KEY_SESSION_KEY, it) }
    }

    private fun resolveSource(intent: Intent?, restoredKey: String?): TextDocumentSource? {
        if (restoredKey != null) {
            TextSessionStore.get(restoredKey)?.source?.let { return it }
        }
        if (intent == null) return null

        val isExternalAlias = intent.component?.className?.endsWith("ExternalTextOpenActivity") == true
        if (!isExternalAlias) {
            val token = intent.getStringExtra(KArchiverTextRuntime.EXTRA_LAUNCH_TOKEN)
            LaunchTokenStore.take(token)?.let { return it }
        }

        val data = intent.data ?: return null
        if (data.scheme != "content") return null
        val ownAuthority = "${packageName}.provider"
        if (data.authority.equals(ownAuthority, ignoreCase = true)) {
            return OwnProviderLaunchRegistry.take(data.toString())
        }

        val name = queryDisplayName(data) ?: data.lastPathSegment ?: "document.txt"
        val canWrite = (intent.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION) != 0
        return TextDocumentSource.UriDocument(data.toString(), name, canWrite)
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
    }

    private companion object {
        const val KEY_SESSION_KEY = "kt_session_key"
    }
}
