package com.homehub.widget.updates

import android.app.Application
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.homehub.widget.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.json.JSONException
import java.io.File
import java.io.IOException

class AppUpdateState(application: Application) : AndroidViewModel(application) {
    private val repository = UpdateRepository(application)
    private var lastAttempt: Long? = null
    private var downloadJob: Job? = null
    val configured = BuildConfig.GITHUB_REPOSITORY.isNotEmpty()
    var release by mutableStateOf<AppRelease?>(null)
        private set
    var checking by mutableStateOf(false)
        private set
    var checked by mutableStateOf(false)
        private set
    var downloading by mutableStateOf(false)
        private set
    var progress by mutableIntStateOf(0)
        private set
    var readyApk by mutableStateOf<File?>(null)
        private set
    var verifying by mutableStateOf(false)
        private set
    var error by mutableStateOf<UpdateFailure?>(null)
        private set

    fun checkIfNeeded() {
        val previous = lastAttempt
        if (previous == null || SystemClock.elapsedRealtime() - previous >= 6 * 60 * 60_000L) check()
    }

    fun check() {
        if (!configured || checking || downloading || verifying) return
        checking = true
        error = null
        lastAttempt = SystemClock.elapsedRealtime()
        viewModelScope.launch {
            try {
                val latest = repository.latest()
                if (latest != release) readyApk = null
                release = latest
                checked = true
            } catch (e: IOException) {
                failed(e)
            } catch (e: JSONException) {
                failed(e)
            } catch (e: IllegalArgumentException) {
                failed(e)
            } finally {
                checking = false
            }
        }
    }

    fun download() {
        val latest = release ?: return
        if (checking || downloading || verifying) return
        error = null
        downloading = true
        progress = 0
        downloadJob = viewModelScope.launch {
            try {
                readyApk = repository.download(latest) { value ->
                    viewModelScope.launch(Dispatchers.Main.immediate) { progress = value }
                }
            } catch (e: IOException) {
                failed(e)
            } finally {
                downloading = false
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
    }

    fun install(openInstaller: (File) -> Unit) {
        val latest = release ?: return
        val apk = readyApk ?: return
        if (verifying || downloading || checking) return
        verifying = true
        error = null
        viewModelScope.launch {
            try {
                repository.verify(apk, latest)
                openInstaller(apk)
            } catch (e: IOException) {
                readyApk = null
                failed(e)
            } finally {
                verifying = false
            }
        }
    }

    fun report(failure: UpdateFailure, cause: Exception) {
        error = failure
        Log.w("HomeHubUpdates", "Update action failed: $failure", cause)
    }

    private fun failed(cause: Exception) {
        report(
            when (cause) {
                is UpdateException -> cause.failure
                is IOException -> UpdateFailure.NETWORK
                else -> UpdateFailure.INVALID_RELEASE
            },
            cause,
        )
    }
}
