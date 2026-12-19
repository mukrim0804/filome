package com.filome.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.filome.app.BuildConfig
import com.filome.app.MainActivity
import com.filome.app.R
import com.filome.app.storage.SafMediaRepository
import com.filome.app.util.LocalNetworkEndpoint
import com.filome.app.util.NetworkUtils
import com.filome.server.FilomeServer
import com.filome.server.FilomeServerState
import com.filome.server.ServerConfig
import com.filome.server.auth.DeviceRecord
import com.filome.server.auth.PendingPairRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class ServerServiceUiState(
    val serverState: FilomeServerState = FilomeServerState.Stopped,
    val port: Int = ServerConfig.DEFAULT_PORT,
    val lanIp: String? = null,
    val endpoints: List<LocalNetworkEndpoint> = emptyList(),
    val mdnsServiceName: String? = null,
    val pairingPin: String? = null,
    val pendingRequests: List<PendingPairRequest> = emptyList(),
    val pairedDevices: List<DeviceRecord> = emptyList(),
) {
    val serverUrl: String?
        get() = if (serverState is FilomeServerState.Running && lanIp != null) {
            "http://$lanIp:$port"
        } else {
            null
        }

    val serverUrls: List<Pair<LocalNetworkEndpoint, String>>
        get() = if (serverState is FilomeServerState.Running) {
            endpoints.map { ep -> ep to "http://${ep.ipAddress}:$port" }
        } else {
            emptyList()
        }
}

class FilomeServerService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var server: FilomeServer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var networkWatchJob: Job? = null
    private var nsdManager: NsdManager? = null
    private var nsdListener: NsdManager.RegistrationListener? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopServerAndSelf()
                return START_NOT_STICKY
            }
            ACTION_START, null -> {
                val port = intent?.getIntExtra(EXTRA_PORT, ServerConfig.DEFAULT_PORT)
                    ?: ServerConfig.DEFAULT_PORT
                startServer(port)
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stopNetworkWatchers()
        unregisterMdns()
        releaseLocks()
        server?.stop()
        server = null
        val freshEndpoints = NetworkUtils.getLocalEndpoints()
        _uiState.value = _uiState.value.copy(
            serverState = FilomeServerState.Stopped,
            lanIp = freshEndpoints.firstOrNull()?.ipAddress,
            endpoints = freshEndpoints,
            mdnsServiceName = null,
            pairingPin = null,
            pendingRequests = emptyList(),
        )
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startServer(preferredPort: Int) {
        val currentState = _uiState.value.serverState
        if (currentState is FilomeServerState.Running || currentState is FilomeServerState.Starting) {
            return
        }

        val detectedEndpoints = NetworkUtils.getLocalEndpoints()
        _uiState.value = _uiState.value.copy(
            serverState = FilomeServerState.Starting,
            port = preferredPort,
            lanIp = detectedEndpoints.firstOrNull()?.ipAddress,
            endpoints = detectedEndpoints,
            mdnsServiceName = null,
        )

        val initialNotification = buildNotification(
            contentText = "Starting Wi-Fi server on port $preferredPort...",
        )
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            initialNotification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )

        acquireLocks()

        serviceScope.launch {
            val deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
            val mediaRepository = SafMediaRepository.getInstance(applicationContext).apply {
                loadCachedSnapshot()
            }
            val challenge = mediaRepository.authManager.issuePairingChallenge()

            var boundPort = preferredPort
            var started = false
            var boundInstance: FilomeServer? = null
            var lastErrorState: FilomeServerState = FilomeServerState.Error("Failed to bind port $preferredPort")

            for (offset in 0..MAX_PORT_FALLBACK_OFFSET) {
                val candidatePort = preferredPort + offset
                val instance = FilomeServer(
                    config = ServerConfig(
                        host = "0.0.0.0",
                        port = candidatePort,
                        deviceName = deviceName.ifBlank { "Android Device" },
                        appVersion = BuildConfig.VERSION_NAME,
                        requireAuth = true,
                    ),
                    mediaRepository = mediaRepository,
                    authManager = mediaRepository.authManager,
                    playbackStore = mediaRepository.playbackStore,
                    subtitleRepository = mediaRepository.subtitleRepository,
                )
                if (instance.start()) {
                    boundPort = candidatePort
                    boundInstance = instance
                    started = true
                    break
                } else {
                    lastErrorState = instance.state.value
                    instance.stop()
                }
            }

            server = boundInstance
            val liveEndpoints = NetworkUtils.getLocalEndpoints()
            val liveIp = liveEndpoints.firstOrNull()?.ipAddress
            val state = boundInstance?.state?.value ?: lastErrorState

            _uiState.value = ServerServiceUiState(
                serverState = state,
                port = boundPort,
                lanIp = liveIp,
                endpoints = liveEndpoints,
                mdnsServiceName = null,
                pairingPin = if (started) challenge.token else null,
                pendingRequests = mediaRepository.authManager.listPendingPairRequests(),
                pairedDevices = mediaRepository.authManager.listDevices(),
            )

            if (started) {
                updateNotification(formatNotificationText(liveEndpoints, boundPort))
                startNetworkWatchers(boundPort)
                registerMdns(boundPort)
                serviceScope.launch {
                    mediaRepository.rescanAllRoots()
                }
            } else {
                releaseLocks()
                stopSelf()
            }
        }
    }

    private fun stopServerAndSelf() {
        serviceScope.launch {
            stopNetworkWatchers()
            unregisterMdns()
            server?.stop()
            server = null
            releaseLocks()
            val freshEndpoints = NetworkUtils.getLocalEndpoints()
            _uiState.value = _uiState.value.copy(
                serverState = FilomeServerState.Stopped,
                lanIp = freshEndpoints.firstOrNull()?.ipAddress,
                endpoints = freshEndpoints,
                mdnsServiceName = null,
                pairingPin = null,
                pendingRequests = emptyList(),
            )
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun startNetworkWatchers(port: Int) {
        stopNetworkWatchers()

        val cm = applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm != null) {
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .build()
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) = syncEndpointsIfChanged(port)
                override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) =
                    syncEndpointsIfChanged(port)
                override fun onLost(network: Network) = syncEndpointsIfChanged(port)
            }
            runCatching {
                cm.registerNetworkCallback(request, callback)
                networkCallback = callback
            }
        }

        // Also poll every 4s while running so Android SoftAP / Mobile Hotspot (swlan0/ap0) changes
        // appear immediately even when ConnectivityManager doesn't emit a callback for hotspot mode.
        networkWatchJob = serviceScope.launch {
            while (isActive) {
                delay(NETWORK_POLL_INTERVAL_MS)
                syncEndpointsIfChanged(port)
            }
        }
    }

    private fun stopNetworkWatchers() {
        networkWatchJob?.cancel()
        networkWatchJob = null
        val cb = networkCallback ?: return
        networkCallback = null
        val cm = applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        runCatching { cm?.unregisterNetworkCallback(cb) }
    }

    private fun syncEndpointsIfChanged(port: Int) {
        val current = _uiState.value
        if (current.serverState !is FilomeServerState.Running) return
        val fresh = NetworkUtils.getLocalEndpoints()
        if (fresh != current.endpoints) {
            _uiState.value = current.copy(
                lanIp = fresh.firstOrNull()?.ipAddress,
                endpoints = fresh,
            )
            updateNotification(formatNotificationText(fresh, port))
        }
    }

    private fun registerMdns(port: Int) {
        unregisterMdns()
        val manager = applicationContext.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        val serviceInfo = NsdServiceInfo().apply {
            serviceName = MDNS_SERVICE_NAME
            serviceType = MDNS_SERVICE_TYPE
            setPort(port)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) {
                _uiState.value = _uiState.value.copy(mdnsServiceName = info.serviceName)
            }

            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                _uiState.value = _uiState.value.copy(mdnsServiceName = null)
            }

            override fun onServiceUnregistered(arg0: NsdServiceInfo) {
                _uiState.value = _uiState.value.copy(mdnsServiceName = null)
            }

            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                _uiState.value = _uiState.value.copy(mdnsServiceName = null)
            }
        }
        nsdManager = manager
        nsdListener = listener
        runCatching {
            manager.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener)
        }.onFailure {
            nsdListener = null
        }
    }

    private fun unregisterMdns() {
        val listener = nsdListener ?: return
        nsdListener = null
        runCatching { nsdManager?.unregisterService(listener) }
        nsdManager = null
    }

    private fun formatNotificationText(endpoints: List<LocalNetworkEndpoint>, port: Int): String {
        val first = endpoints.firstOrNull()
        return if (first != null) {
            "${first.kind.label}: http://${first.ipAddress}:$port"
        } else {
            "Active on port $port — turn on Wi-Fi or Hotspot HP"
        }
    }

    private fun acquireLocks() {
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (wakeLock == null) {
            wakeLock = powerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "Filome::ServerWakeLock",
            ).apply {
                setReferenceCounted(false)
                acquire(MAX_WAKELOCK_MS)
            }
        }

        val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        if (wifiLock == null) {
            val lockMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            } else {
                @Suppress("DEPRECATION")
                WifiManager.WIFI_MODE_FULL_HIGH_PERF
            }
            wifiLock = wifiManager.createWifiLock(lockMode, "Filome::ServerWifiLock").apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    private fun releaseLocks() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        wifiLock?.let { if (it.isHeld) it.release() }
        wifiLock = null
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.notification_channel_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun updateNotification(contentText: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification(contentText))
    }

    private fun buildNotification(contentText: String): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, FilomeServerService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_filome)
            .setContentTitle("FILOME Server Active")
            .setContentText(contentText)
            .setOngoing(true)
            .setContentIntent(openAppIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopIntent)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "filome_server_channel"
        private const val NOTIFICATION_ID = 1001
        private const val MAX_WAKELOCK_MS = 12L * 60L * 60L * 1000L
        private const val MAX_PORT_FALLBACK_OFFSET = 5
        private const val NETWORK_POLL_INTERVAL_MS = 4_000L
        private const val MDNS_SERVICE_NAME = "FILOME"
        private const val MDNS_SERVICE_TYPE = "_http._tcp."

        const val ACTION_START = "com.filome.app.action.START_SERVER"
        const val ACTION_STOP = "com.filome.app.action.STOP_SERVER"
        const val EXTRA_PORT = "extra_port"

        private val _uiState = MutableStateFlow(ServerServiceUiState())
        val uiState: StateFlow<ServerServiceUiState> = _uiState.asStateFlow()

        fun refreshNetworkIp() {
            val fresh = NetworkUtils.getLocalEndpoints()
            _uiState.value = _uiState.value.copy(
                lanIp = fresh.firstOrNull()?.ipAddress,
                endpoints = fresh,
            )
        }

        fun refreshPairingState(context: Context) {
            val repo = SafMediaRepository.getInstance(context)
            val challenge = repo.authManager.currentPairingChallenge()
            val fresh = NetworkUtils.getLocalEndpoints()
            _uiState.value = _uiState.value.copy(
                lanIp = fresh.firstOrNull()?.ipAddress,
                endpoints = fresh,
                pairingPin = challenge?.token,
                pendingRequests = repo.authManager.listPendingPairRequests(),
                pairedDevices = repo.authManager.listDevices(),
            )
        }

        fun regeneratePairingCode(context: Context) {
            val repo = SafMediaRepository.getInstance(context)
            val challenge = repo.authManager.issuePairingChallenge()
            _uiState.value = _uiState.value.copy(
                pairingPin = challenge.token,
                pendingRequests = repo.authManager.listPendingPairRequests(),
                pairedDevices = repo.authManager.listDevices(),
            )
        }

        fun approvePairRequest(context: Context, scannedOrRequestId: String): Boolean {
            val repo = SafMediaRepository.getInstance(context)
            val ok = repo.authManager.approvePairRequestFromHost(scannedOrRequestId)
            refreshPairingState(context)
            return ok
        }

        fun rejectPairRequest(context: Context, requestId: String) {
            val repo = SafMediaRepository.getInstance(context)
            repo.authManager.rejectPairRequestFromHost(requestId)
            refreshPairingState(context)
        }

        fun revokeDevice(context: Context, deviceId: String) {
            val repo = SafMediaRepository.getInstance(context)
            repo.playbackStore.closeSessionsForDevice(deviceId, System.currentTimeMillis())
            repo.authManager.revokeDevice(deviceId)
            refreshPairingState(context)
        }

        fun start(context: Context, port: Int = ServerConfig.DEFAULT_PORT) {
            val intent = Intent(context, FilomeServerService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_PORT, port)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, FilomeServerService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
