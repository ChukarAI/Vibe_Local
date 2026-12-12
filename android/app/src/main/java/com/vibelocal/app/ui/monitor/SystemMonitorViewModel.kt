package com.vibelocal.app.ui.monitor

import android.Manifest
import android.app.ActivityManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.usb.UsbManager
import android.net.wifi.WifiManager
import android.opengl.EGL14
import android.opengl.GLES20
import android.os.BatteryManager
import android.os.Build
import android.os.Process
import android.os.StatFs
import android.os.SystemClock
import android.util.Log
import android.view.WindowManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.vibelocal.app.AppContainer
import com.vibelocal.app.VibeLocalApp
import com.vibelocal.app.core.detectNpuLabel
import com.vibelocal.app.core.ThermalGovernor
import com.vibelocal.app.data.TemperatureUnit
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class MonitorUiState(
    // Device — static, read once at startup.
    val deviceName: String = "",
    val androidVersion: String = "",
    val chipset: String = "",
    /** CPU model from /proc/cpuinfo ("Hardware" line); null when unreadable. */
    val cpuModel: String? = null,
    val cpuCores: Int = 0,
    /** "1080 × 2400" from the real display metrics; null when unreadable. */
    val displaySize: String? = null,
    val refreshRateHz: Float? = null,
    /** Vibe Grid coordinator URL from AppPrefs (default port 7900). */
    val gridCoordinator: String = "",
    /** NPU detection label ("Hexagon") or null when no NPU is
     * detected. Static, read once. Detection state only — NPU
     * execution is not wired yet, so there is no usage percentage. */
    val npuLabel: String? = null,
    /** Loaded model's engine/device from engine status (live):
     * engine "llama-server"/"bitnet-server", device "HTP0"/"CPU",
     * deviceNote = why the NPU was not used although detected. */
    val engineName: String? = null,
    val engineDevice: String? = null,
    val engineDeviceNote: String? = null,
    // CPU — live, refreshed every 5 s. This is Vibe Local's OWN cpu
    // usage: the app process plus its `llama-server` child (when a
    // model is loaded), as % of total device capacity (100 = all
    // cores busy). System-wide CPU is NOT shown: SELinux denies
    // /proc/stat to regular apps since Android 8, so there is no
    // honest way to read it. Own-process CPU comes from
    // /proc/self/stat (utime+stime, fields 14/15) and the child's
    // from /proc/<pid>/stat — both are the app's own UID, so the
    // hidepid=2 mount lets the app read them. The child PID comes
    // from the engine status (`server_pid`); without a loaded model
    // the number is the app process alone. Never fabricated: when
    // the reads fail the value stays null and the strip hides the
    // cell instead of showing n/a.
    val cpuPercent: Double? = null,
    /** GPU model from GLES GL_RENDERER; null until probed, "" when the
     * probe ran and the device reported nothing. GPU *usage* is never
     * shown: Android has no public API for it. */
    val gpuModel: String? = null,
    /** Temperature display unit (Settings → Customization). The strip
     * shows the bare number in this unit; the System Monitor screen
     * shows the value with its symbol. */
    val temperatureUnit: TemperatureUnit = TemperatureUnit.CELSIUS,
    // Memory — live.
    val ramUsedMb: Long = 0L,
    val ramTotalMb: Long = 0L,
    /** RAM usage %, 2 decimals. */
    val ramPercent: Double = 0.0,
    val storageFreeBytes: Long = 0L,
    val storageTotalBytes: Long = 0L,
    // Battery + thermal — live.
    val batteryPercent: Int? = null,
    val batteryCharging: Boolean = false,
    val batteryTempCelsius: Double? = null,
    val batteryHealth: String? = null,
    val thermalCelsius: Double? = null,
    /** PowerManager.THERMAL_STATUS_* value. */
    val thermalStatus: Int = 0,
    // Connectivity — live.
    val wifiEnabled: Boolean = false,
    /** Connected SSID; null when not connected. */
    val wifiSsid: String? = null,
    /** True when the SSID cannot be read because the location permission
     * (needed for SSIDs on modern Android) is not granted. The app never
     * requests it silently; the row says so instead. */
    val wifiSsidPermissionNeeded: Boolean = false,
    val wifiIp: String? = null,
    val wifiRssiDbm: Int? = null,
    val wifiLinkSpeedMbps: Int? = null,
    /** "2.4 GHz" / "5 GHz" / "6 GHz". */
    val wifiBand: String? = null,
    /** True when Bluetooth values may be read (pre-Android 12, or
     * BLUETOOTH_CONNECT granted). Otherwise the rows say permission
     * needed; the app never requests it silently. */
    val btPermitted: Boolean = false,
    val btEnabled: Boolean? = null,
    val btName: String? = null,
    val btPairedCount: Int? = null,
    // USB — live.
    val usbConnected: Boolean = false,
    /** Raw USB function from the USB_STATE broadcast ("mtp", "ptp",
     * "midi", "rndis", ...); null when the device reports none. */
    val usbFunction: String? = null,
    val usbVoltageVolts: Double? = null,
    /** Charging current in mA; null when not charging or not reported. */
    val usbCurrentMa: Int? = null,
    /** Attached USB devices via OTG (listing needs no permission). */
    val usbDeviceCount: Int = 0,
    val usbDeviceNames: List<String> = emptyList(),
)

/**
 * System Monitor (parity spec §2.12, route `/system-monitor`): the
 * phone's own info, all values REAL and measured on-device, never
 * fabricated. CPU is Vibe Local's own (app process + llama-server
 * child, /proc/self/stat and /proc/<pid>/stat deltas — system-wide
 * /proc/stat is SELinux-denied to apps); RAM from ActivityManager;
 * battery from the sticky battery broadcast; thermal from the governor;
 * storage from StatFs; display from WindowManager; GPU model from a
 * one-shot EGL probe of GL_RENDERER; Wi-Fi from WifiManager; Bluetooth
 * from BluetoothManager (permission-gated); USB from the sticky
 * USB_STATE broadcast + UsbManager.getDeviceList(). Live values poll
 * every 5 s; static values are read once. Anything a device does not
 * report stays an honest n/a with the reason on screen.
 *
 * Honest limits, by design: GPU *usage* has no public Android API;
 * the USB port type (USB-C vs micro-USB) is not exposed by any API
 * and is never guessed from the model; ADB/debugging state is not
 * readable by a regular app and is never claimed.
 */
class SystemMonitorViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(
        MonitorUiState(
            deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
            androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            chipset = Build.HARDWARE,
            cpuCores = Runtime.getRuntime().availableProcessors(),
            gridCoordinator = container.prefs.gridCoordinator,
        ),
    )
    val state: StateFlow<MonitorUiState> = _state.asStateFlow()

    // Baseline for the app-CPU delta (process ticks + wall clock).
    // Seeded at creation so the first sample already has a delta.
    private var prevAppCpu: AppCpuSample? = null
    // Last known llama-server child PID (from the engine status);
    // null when no model is loaded. Refreshed on every sample.
    private var lastServerPid: Int? = null
    private var gpuProbed = false
    // The app-CPU read failure is logged once, not on every 5 s
    // sample: a denied file fails identically every time, and a
    // warning per sample would spam logcat.
    private var cpuReadFailureLogged = false

    init {
        viewModelScope.launch {
            container.thermalGovernor.state.collect { thermal ->
                _state.update {
                    it.copy(
                        thermalCelsius = thermal.effectiveCelsius,
                        thermalStatus = thermal.powerStatus,
                    )
                }
            }
        }
        viewModelScope.launch {
            // Seed the app-CPU baseline at creation, before the first
            // sample: the first sample then diffs against a baseline
            // taken at startup. When the seed read fails the sample
            // below establishes the baseline instead and the CPU
            // value appears one poll later.
            prevAppCpu = withContext(Dispatchers.IO) { readAppCpuSample() }
            val cpuModel = withContext(Dispatchers.IO) { readCpuModel() }
            val npuLabel = withContext(Dispatchers.IO) { detectNpuLabel() }
            _state.update { it.copy(cpuModel = cpuModel, npuLabel = npuLabel) }
            while (isActive) {
                sample()
                delay(REFRESH_MS)
            }
        }
    }

    private suspend fun sample() {
        val snapshot = withContext(Dispatchers.IO) { readSnapshot() }
        // Vibe Local CPU: app process + llama-server child, as % of
        // total device capacity. The child PID comes from the engine
        // status each sample. A status call that succeeds reporting
        // null means the model is unloaded, so the child is cleared;
        // a call that itself fails keeps the last known PID.
        val statusResult = withContext(Dispatchers.IO) {
            runCatching { container.repository.status() }
        }
        if (statusResult.isSuccess) {
            val st = statusResult.getOrNull()?.getOrNull()
            lastServerPid = st?.serverPid
            _state.update {
                it.copy(
                    engineName = st?.engine,
                    engineDevice = st?.device,
                    engineDeviceNote = st?.deviceNote,
                )
            }
        }
        val current = withContext(Dispatchers.IO) { readAppCpuSample() }
        val prev = prevAppCpu
        val cpuPercent = if (prev != null && current != null) {
            val tickDelta = current.ticks - prev.ticks
            val wallSecs = (current.wallMs - prev.wallMs) / 1000.0
            val cores = _state.value.cpuCores
                .takeIf { it > 0 } ?: Runtime.getRuntime().availableProcessors()
            if (tickDelta >= 0 && wallSecs > 0) {
                (tickDelta / clockTicksPerSecond / wallSecs / cores * 100.0)
                    .coerceIn(0.0, 100.0)
            } else {
                null
            }
        } else {
            null
        }
        if (current != null) prevAppCpu = current
        val ramPercent = if (snapshot.ramTotalMb > 0) {
            snapshot.ramUsedMb.toDouble() / snapshot.ramTotalMb * 100.0
        } else {
            0.0
        }
        _state.update {
            it.copy(
                cpuPercent = cpuPercent ?: it.cpuPercent,
                temperatureUnit = container.prefs.temperatureUnit,
                gpuModel = snapshot.gpuModel ?: it.gpuModel,
                ramUsedMb = snapshot.ramUsedMb,
                ramTotalMb = snapshot.ramTotalMb,
                ramPercent = ramPercent,
                storageFreeBytes = snapshot.storageFreeBytes,
                storageTotalBytes = snapshot.storageTotalBytes,
                batteryPercent = snapshot.batteryPercent,
                batteryCharging = snapshot.charging,
                batteryTempCelsius = snapshot.batteryTempCelsius,
                batteryHealth = snapshot.batteryHealth,
                displaySize = snapshot.displaySize ?: it.displaySize,
                refreshRateHz = snapshot.refreshRateHz ?: it.refreshRateHz,
                wifiEnabled = snapshot.wifiEnabled,
                wifiSsid = snapshot.wifiSsid,
                wifiSsidPermissionNeeded = snapshot.wifiSsidPermissionNeeded,
                wifiIp = snapshot.wifiIp,
                wifiRssiDbm = snapshot.wifiRssiDbm,
                wifiLinkSpeedMbps = snapshot.wifiLinkSpeedMbps,
                wifiBand = snapshot.wifiBand,
                btPermitted = snapshot.btPermitted,
                btEnabled = snapshot.btEnabled,
                btName = snapshot.btName,
                btPairedCount = snapshot.btPairedCount,
                usbConnected = snapshot.usbConnected,
                usbFunction = snapshot.usbFunction,
                usbVoltageVolts = snapshot.usbVoltageVolts,
                usbCurrentMa = snapshot.usbCurrentMa,
                usbDeviceCount = snapshot.usbDeviceCount,
                usbDeviceNames = snapshot.usbDeviceNames,
            )
        }
    }

    private fun readSnapshot(): MonitorSample {
        val context = container.appContext
        val gpuModel = if (!gpuProbed) {
            gpuProbed = true
            readGpuRenderer()
        } else {
            null
        }

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mem = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mem)

        val stat = runCatching { StatFs(context.filesDir.absolutePath) }.getOrNull()
        val storageTotal = stat?.let { it.blockCountLong * it.blockSizeLong } ?: 0L
        val storageFree = stat?.let { it.availableBlocksLong * it.blockSizeLong } ?: 0L

        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val status = battery?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val tempTenths = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
        val health = battery?.getIntExtra(BatteryManager.EXTRA_HEALTH, -1) ?: -1
        val voltageMv = battery?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) ?: -1
        val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val currentUa = runCatching {
            batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        }.getOrNull()

        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val display = runCatching { wm.defaultDisplay }.getOrNull()
        val metrics = display?.let {
            runCatching {
                val m = android.util.DisplayMetrics()
                @Suppress("DEPRECATION")
                it.getRealMetrics(m)
                m
            }.getOrNull()
        }
        val displaySize = metrics?.let { "${it.widthPixels} × ${it.heightPixels}" }
        val refreshRateHz = display?.let {
            runCatching { it.refreshRate }.getOrNull()
        }

        val wifi = readWifi(context)
        val bluetooth = readBluetooth(context)
        val usb = readUsb(context, charging, voltageMv, currentUa)

        return MonitorSample(
            gpuModel = gpuModel,
            ramUsedMb = (mem.totalMem - mem.availMem) / (1024L * 1024L),
            ramTotalMb = mem.totalMem / (1024L * 1024L),
            storageFreeBytes = storageFree,
            storageTotalBytes = storageTotal,
            batteryPercent = if (level >= 0 && scale > 0) level * 100 / scale else null,
            charging = charging,
            batteryTempCelsius = if (tempTenths >= 0) tempTenths / 10.0 else null,
            batteryHealth = if (health >= 0) batteryHealthName(health) else null,
            displaySize = displaySize,
            refreshRateHz = refreshRateHz,
            wifiEnabled = wifi.enabled,
            wifiSsid = wifi.ssid,
            wifiSsidPermissionNeeded = wifi.ssidPermissionNeeded,
            wifiIp = wifi.ip,
            wifiRssiDbm = wifi.rssiDbm,
            wifiLinkSpeedMbps = wifi.linkSpeedMbps,
            wifiBand = wifi.band,
            btPermitted = bluetooth.permitted,
            btEnabled = bluetooth.enabled,
            btName = bluetooth.name,
            btPairedCount = bluetooth.pairedCount,
            usbConnected = usb.connected,
            usbFunction = usb.function,
            usbVoltageVolts = usb.voltageVolts,
            usbCurrentMa = usb.currentMa,
            usbDeviceCount = usb.deviceCount,
            usbDeviceNames = usb.deviceNames,
        )
    }

    private fun readWifi(context: Context): WifiInfo {
        val wifiManager = runCatching {
            context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        }.getOrNull() ?: return WifiInfo(enabled = false)
        val enabled = runCatching { wifiManager.isWifiEnabled }.getOrDefault(false)
        if (!enabled) return WifiInfo(enabled = false)
        val info = runCatching { wifiManager.connectionInfo }.getOrNull()
            ?: return WifiInfo(enabled = true)
        val locationGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val rawSsid = info.ssid
        val ssid = if (rawSsid.isNullOrBlank() || rawSsid == "<unknown ssid>") null else rawSsid
        val ip = info.ipAddress
        val ipString = if (ip != 0) {
            "${ip and 0xff}.${(ip shr 8) and 0xff}.${(ip shr 16) and 0xff}.${(ip shr 24) and 0xff}"
        } else {
            null
        }
        val frequency = info.frequency
        val band = when {
            frequency <= 0 -> null
            frequency < 3000 -> "2.4 GHz"
            frequency < 6000 -> "5 GHz"
            else -> "6 GHz"
        }
        return WifiInfo(
            enabled = true,
            ssid = ssid,
            // The SSID reads as "<unknown ssid>" without the location
            // permission; never show that placeholder as a network name.
            ssidPermissionNeeded = !locationGranted && ssid == null && ipString == null,
            ip = ipString,
            rssiDbm = if (info.rssi != INVALID_RSSI) info.rssi else null,
            linkSpeedMbps = if (info.linkSpeed > 0) info.linkSpeed else null,
            band = band,
        )
    }

    private fun readBluetooth(context: Context): BluetoothInfo {
        // Android 12+ gates the adapter name and bonded list behind
        // BLUETOOTH_CONNECT. Without it every call throws, so check
        // first and report "permission needed" instead of crashing.
        val permitted = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT,
            ) == PackageManager.PERMISSION_GRANTED
        if (!permitted) return BluetoothInfo(permitted = false)
        val adapter = runCatching {
            (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
        }.getOrNull() ?: return BluetoothInfo(permitted = true)
        val enabled = runCatching { adapter.isEnabled }.getOrNull()
        val name = runCatching { adapter.name }.getOrNull()
        val paired = runCatching { adapter.bondedDevices?.size }.getOrNull()
        return BluetoothInfo(
            permitted = true,
            enabled = enabled,
            name = name?.takeIf { it.isNotBlank() },
            pairedCount = paired,
        )
    }

    private fun readUsb(
        context: Context,
        charging: Boolean,
        voltageMv: Int,
        currentUa: Int?,
    ): UsbInfo {
        // Sticky USB_STATE broadcast: "connected" / "configured" /
        // "function" ("mtp", "ptp", "midi", "rndis", ...). The function
        // key has no public constant, so the literal is used; a missing
        // value means the device reports no function (charging only).
        val state = context.registerReceiver(
            null,
            IntentFilter(ACTION_USB_STATE),
        )
        val connected = state?.getBooleanExtra(USB_CONNECTED, false) ?: false
        val function = state?.getStringExtra("function")?.takeIf { it.isNotBlank() }
        val voltageVolts = if (voltageMv > 0) voltageMv / 1000.0 else null
        // Current is negative while discharging and Int.MIN_VALUE when
        // the device does not report it; only a charging current counts.
        val currentMa = if (charging && currentUa != null && currentUa != Int.MIN_VALUE && currentUa > 0) {
            currentUa / 1000
        } else {
            null
        }
        val usbManager = runCatching {
            context.getSystemService(Context.USB_SERVICE) as UsbManager
        }.getOrNull()
        // Listing needs no permission; opening a device would.
        val devices = runCatching { usbManager?.deviceList?.values?.toList() }.getOrNull()
            ?: emptyList()
        val names = devices.mapNotNull {
            runCatching { it.productName ?: it.deviceName }.getOrNull()
                ?.takeIf { name -> name.isNotBlank() }
        }
        return UsbInfo(
            connected = connected,
            function = function,
            voltageVolts = voltageVolts,
            currentMa = currentMa,
            deviceCount = devices.size,
            deviceNames = names,
        )
    }

    // Clock ticks per second for /proc/*/stat times (Android uses
    // 100; read from the OS with that fallback).
    private val clockTicksPerSecond: Double =
        runCatching { android.system.Os.sysconf(android.system.OsConstants._SC_CLK_TCK).toDouble() }
            .getOrNull()?.takeIf { it > 0 } ?: 100.0

    private fun readAppCpuSample(): AppCpuSample? {
        val ticks = readProcessCpuTicks(Process.myPid())
            ?.plus(lastServerPid?.let { readProcessCpuTicks(it) } ?: 0L)
            ?: return null
        return AppCpuSample(ticks = ticks, wallMs = SystemClock.elapsedRealtime())
    }

    /**
     * CPU ticks (utime + stime, fields 14/15) for one process from
     * its own `/proc/<pid>/stat`. Readable for the app's own PID and
     * for same-UID children (hidepid=2) — unlike system-wide
     * /proc/stat, which SELinux denies. The comm field may contain
     * spaces and parentheses, so fields are split after the LAST
     * ')': the remaining list starts at field 3, making utime
     * index 11 and stime index 12. A failed read logs once and
     * returns null; a missing child (dead PID) also returns null
     * and contributes nothing.
     */
    private fun readProcessCpuTicks(pid: Int): Long? {
        return runCatching {
            val line = java.io.File("/proc/$pid/stat").bufferedReader().use { it.readLine() }
                ?: return null
            val afterComm = line.substringAfterLast(')', "")
            if (afterComm.isEmpty()) return null
            val fields = afterComm.trim().split(Regex("\\s+"))
            if (fields.size < 13) return null
            val utime = fields[11].toLongOrNull() ?: return null
            val stime = fields[12].toLongOrNull() ?: return null
            utime + stime
        }.onFailure {
            if (!cpuReadFailureLogged) {
                cpuReadFailureLogged = true
                Log.w("SystemMonitor", "App CPU read failed; /proc/$pid/stat unreadable", it)
            }
        }.getOrNull()
    }

    private fun readCpuModel(): String? {
        return runCatching {
            java.io.File("/proc/cpuinfo").bufferedReader().useLines { lines ->
                lines.firstOrNull { line ->
                    line.startsWith("Hardware") || line.startsWith("model name")
                }?.substringAfter(':')?.trim()?.takeIf { it.isNotBlank() }
            }
        }.getOrNull()
    }

    /**
     * GPU model via a one-shot EGL pbuffer probe of GL_RENDERER
     * (e.g. "Mali-G615 MC2"). Runs once, on the sampling thread;
     * returns "" when EGL cannot be initialised, so the screen can
     * tell "not reported" apart from "not probed yet".
     *
     * The EGL10 interface lives in javax.microedition.khronos.egl,
     * not android.opengl (there is no android.opengl.EGL10), and it
     * is obtained from EGLContext.getEGL(), not
     * android.opengl.EGLContext.getEGL() (hidden). EGL_OPENGL_ES2_BIT
     * and EGL_CONTEXT_CLIENT_VERSION are EGL 1.3 bits the EGL10
     * binding does not declare, so they come from EGL14.
     */
    private fun readGpuRenderer(): String {
        return runCatching {
            val egl = EGLContext.getEGL() as EGL10
            val display = egl.eglGetDisplay(EGL10.EGL_DEFAULT_DISPLAY)
            val version = IntArray(2)
            if (!egl.eglInitialize(display, version)) return ""
            try {
                val configAttribs = intArrayOf(
                    EGL10.EGL_SURFACE_TYPE, EGL10.EGL_PBUFFER_BIT,
                    EGL10.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                    EGL10.EGL_RED_SIZE, 8,
                    EGL10.EGL_GREEN_SIZE, 8,
                    EGL10.EGL_BLUE_SIZE, 8,
                    EGL10.EGL_ALPHA_SIZE, 8,
                    EGL10.EGL_NONE,
                )
                val configs = arrayOfNulls<EGLConfig>(1)
                val numConfigs = IntArray(1)
                if (!egl.eglChooseConfig(display, configAttribs, configs, 1, numConfigs) ||
                    numConfigs[0] == 0 || configs[0] == null
                ) {
                    return ""
                }
                val surfaceAttribs = intArrayOf(
                    EGL10.EGL_WIDTH, 1,
                    EGL10.EGL_HEIGHT, 1,
                    EGL10.EGL_NONE,
                )
                val surface = egl.eglCreatePbufferSurface(display, configs[0], surfaceAttribs)
                val contextAttribs = intArrayOf(
                    EGL14.EGL_CONTEXT_CLIENT_VERSION, 2,
                    EGL10.EGL_NONE,
                )
                val context = egl.eglCreateContext(
                    display, configs[0], EGL10.EGL_NO_CONTEXT, contextAttribs,
                )
                if (surface == EGL10.EGL_NO_SURFACE ||
                    context == EGL10.EGL_NO_CONTEXT
                ) {
                    return ""
                }
                try {
                    egl.eglMakeCurrent(display, surface, surface, context)
                    GLES20.glGetString(GLES20.GL_RENDERER)
                        ?.takeIf { it.isNotBlank() } ?: ""
                } finally {
                    egl.eglMakeCurrent(
                        display,
                        EGL10.EGL_NO_SURFACE,
                        EGL10.EGL_NO_SURFACE,
                        EGL10.EGL_NO_CONTEXT,
                    )
                    egl.eglDestroySurface(display, surface)
                    egl.eglDestroyContext(display, context)
                }
            } finally {
                egl.eglTerminate(display)
            }
        }.getOrDefault("")
    }

    private fun Long?.orZero(): Long = this ?: 0L

    companion object {
        private const val REFRESH_MS = 5000L

        /** WifiInfo.INVALID_RSSI (-127) is @hide/@SystemApi, so the
         * literal is used: -127 means "no RSSI measurement yet". */
        private const val INVALID_RSSI = -127

        /** UsbManager.ACTION_USB_STATE and UsbManager.USB_CONNECTED are
         * @hide, so the documented broadcast strings are used. */
        private const val ACTION_USB_STATE = "android.hardware.usb.action.USB_STATE"
        private const val USB_CONNECTED = "connected"

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as VibeLocalApp
                SystemMonitorViewModel(app.container)
            }
        }
    }
}

/** One app-CPU baseline: total process ticks + wall clock. */
private data class AppCpuSample(val ticks: Long, val wallMs: Long)

private data class WifiInfo(
    val enabled: Boolean,
    val ssid: String? = null,
    val ssidPermissionNeeded: Boolean = false,
    val ip: String? = null,
    val rssiDbm: Int? = null,
    val linkSpeedMbps: Int? = null,
    val band: String? = null,
)

private data class BluetoothInfo(
    val permitted: Boolean,
    val enabled: Boolean? = null,
    val name: String? = null,
    val pairedCount: Int? = null,
)

private data class UsbInfo(
    val connected: Boolean,
    val function: String? = null,
    val voltageVolts: Double? = null,
    val currentMa: Int? = null,
    val deviceCount: Int = 0,
    val deviceNames: List<String> = emptyList(),
)

private data class MonitorSample(
    val gpuModel: String?,
    val ramUsedMb: Long,
    val ramTotalMb: Long,
    val storageFreeBytes: Long,
    val storageTotalBytes: Long,
    val batteryPercent: Int?,
    val charging: Boolean,
    val batteryTempCelsius: Double?,
    val batteryHealth: String?,
    val displaySize: String?,
    val refreshRateHz: Float?,
    val wifiEnabled: Boolean,
    val wifiSsid: String?,
    val wifiSsidPermissionNeeded: Boolean,
    val wifiIp: String?,
    val wifiRssiDbm: Int?,
    val wifiLinkSpeedMbps: Int?,
    val wifiBand: String?,
    val btPermitted: Boolean,
    val btEnabled: Boolean?,
    val btName: String?,
    val btPairedCount: Int?,
    val usbConnected: Boolean,
    val usbFunction: String?,
    val usbVoltageVolts: Double?,
    val usbCurrentMa: Int?,
    val usbDeviceCount: Int,
    val usbDeviceNames: List<String>,
)

/** Thermal status name, mirroring MainScreen's mapping. */
fun thermalStatusName(status: Int): String = when (status) {
    android.os.PowerManager.THERMAL_STATUS_NONE -> "none"
    android.os.PowerManager.THERMAL_STATUS_LIGHT -> "light"
    android.os.PowerManager.THERMAL_STATUS_MODERATE -> "moderate"
    android.os.PowerManager.THERMAL_STATUS_SEVERE -> "severe"
    android.os.PowerManager.THERMAL_STATUS_CRITICAL -> "critical"
    android.os.PowerManager.THERMAL_STATUS_EMERGENCY -> "emergency"
    android.os.PowerManager.THERMAL_STATUS_SHUTDOWN -> "shutdown"
    else -> "none"
}

/** Battery health name from BatteryManager.EXTRA_HEALTH. */
fun batteryHealthName(health: Int): String = when (health) {
    BatteryManager.BATTERY_HEALTH_GOOD -> "good"
    BatteryManager.BATTERY_HEALTH_OVERHEAT -> "overheating"
    BatteryManager.BATTERY_HEALTH_DEAD -> "dead"
    BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "over voltage"
    BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "unknown"
    BatteryManager.BATTERY_HEALTH_COLD -> "cold"
    else -> "unknown"
}
