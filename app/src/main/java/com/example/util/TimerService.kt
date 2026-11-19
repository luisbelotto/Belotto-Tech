package com.example.util

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

data class ActiveTimerState(
    val ticketId: Long? = null,
    val ticketNumber: String = "",
    val clientName: String = "",
    val seconds: Long = 0L,
    val isRunning: Boolean = false,
    val baseSeconds: Long = seconds,
    val startedAtWallMs: Long = 0L
)

class TimerService : Service() {

    private val serviceScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private var timerJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    companion object {
        const val NOTIFICATION_ID = 1001
        private const val PREFS_NAME = "belotto_active_timers"
        private const val KEY_TIMERS_JSON = "timers_json_v1"

        const val ACTION_START = "ACTION_START"
        const val ACTION_PAUSE = "ACTION_PAUSE"
        const val ACTION_STOP = "ACTION_STOP"
        const val ACTION_UPDATE_SECONDS = "ACTION_UPDATE_SECONDS"
        const val ACTION_RESTORE = "ACTION_RESTORE"
        const val EXTRA_TICKET_ID = "EXTRA_TICKET_ID"
        const val EXTRA_TICKET_NUMBER = "EXTRA_TICKET_NUMBER"
        const val EXTRA_CLIENT_NAME = "EXTRA_CLIENT_NAME"
        const val EXTRA_INITIAL_SECONDS = "EXTRA_INITIAL_SECONDS"

        private val _timersMap = MutableStateFlow<Map<Long, ActiveTimerState>>(emptyMap())
        val timersMap: StateFlow<Map<Long, ActiveTimerState>> = _timersMap.asStateFlow()

        private val _timerState = MutableStateFlow(ActiveTimerState())
        val timerState: StateFlow<ActiveTimerState> = _timerState.asStateFlow()

        private fun syncLegacyTimerState() {
            val map = _timersMap.value
            _timerState.value = map.values.firstOrNull { it.isRunning }
                ?: map.values.firstOrNull()
                ?: ActiveTimerState()
        }

        private fun recalculateMap(
            map: Map<Long, ActiveTimerState>,
            nowMs: Long = System.currentTimeMillis()
        ): Map<Long, ActiveTimerState> {
            return map.mapValues { (_, state) ->
                if (state.isRunning && state.startedAtWallMs > 0L) {
                    val elapsed = ((nowMs - state.startedAtWallMs) / 1000L).coerceAtLeast(0L)
                    state.copy(seconds = state.baseSeconds + elapsed)
                } else {
                    state
                }
            }
        }

        private fun persistTimers(context: Context, map: Map<Long, ActiveTimerState>) {
            try {
                val arr = JSONArray()
                map.values.forEach { st ->
                    val ticketId = st.ticketId ?: return@forEach
                    val obj = JSONObject().apply {
                        put("ticketId", ticketId)
                        put("ticketNumber", st.ticketNumber)
                        put("clientName", st.clientName)
                        put("seconds", st.seconds)
                        put("isRunning", st.isRunning)
                        put("baseSeconds", st.baseSeconds)
                        put("startedAtWallMs", st.startedAtWallMs)
                    }
                    arr.put(obj)
                }
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_TIMERS_JSON, arr.toString())
                    .apply()
            } catch (_: Exception) {
            }
        }

        private fun loadPersistedTimers(context: Context): Map<Long, ActiveTimerState> {
            return try {
                val json = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .getString(KEY_TIMERS_JSON, null) ?: return emptyMap()
                val arr = JSONArray(json)
                val map = LinkedHashMap<Long, ActiveTimerState>()
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val ticketId = obj.optLong("ticketId", -1L)
                    if (ticketId > 0L) {
                        val sec = obj.optLong("seconds", 0L)
                        val base = obj.optLong("baseSeconds", sec)
                        val startedAt = obj.optLong("startedAtWallMs", 0L)
                        val running = obj.optBoolean("isRunning", false)
                        map[ticketId] = ActiveTimerState(
                            ticketId = ticketId,
                            ticketNumber = obj.optString("ticketNumber", ""),
                            clientName = obj.optString("clientName", ""),
                            seconds = sec,
                            isRunning = running,
                            baseSeconds = base,
                            startedAtWallMs = startedAt
                        )
                    }
                }
                recalculateMap(map)
            } catch (_: Exception) {
                emptyMap()
            }
        }

        fun restoreIfRunning(context: Context) {
            if (_timersMap.value.isEmpty()) {
                val loaded = loadPersistedTimers(context)
                if (loaded.isNotEmpty()) {
                    _timersMap.value = loaded
                    syncLegacyTimerState()
                }
            } else {
                val recalculated = recalculateMap(_timersMap.value)
                _timersMap.value = recalculated
                syncLegacyTimerState()
            }

            if (_timersMap.value.values.any { it.isRunning }) {
                try {
                    val intent = Intent(context, TimerService::class.java).apply {
                        action = ACTION_RESTORE
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        context.startForegroundService(intent)
                    } else {
                        context.startService(intent)
                    }
                } catch (_: Exception) {
                }
            }
        }

        fun startTimer(context: Context, ticketId: Long, ticketNumber: String, clientName: String, initialSeconds: Long) {
            val intent = Intent(context, TimerService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_TICKET_ID, ticketId)
                putExtra(EXTRA_TICKET_NUMBER, ticketNumber)
                putExtra(EXTRA_CLIENT_NAME, clientName)
                putExtra(EXTRA_INITIAL_SECONDS, initialSeconds)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun pauseTimer(context: Context, ticketId: Long? = null) {
            val intent = Intent(context, TimerService::class.java).apply {
                action = ACTION_PAUSE
                if (ticketId != null) putExtra(EXTRA_TICKET_ID, ticketId)
            }
            context.startService(intent)
        }

        fun stopTimer(context: Context, ticketId: Long? = null) {
            val intent = Intent(context, TimerService::class.java).apply {
                action = ACTION_STOP
                if (ticketId != null) putExtra(EXTRA_TICKET_ID, ticketId)
            }
            context.startService(intent)
        }

        fun updateTimerSeconds(context: Context, ticketId: Long, seconds: Long) {
            val intent = Intent(context, TimerService::class.java).apply {
                action = ACTION_UPDATE_SECONDS
                putExtra(EXTRA_TICKET_ID, ticketId)
                putExtra(EXTRA_INITIAL_SECONDS, seconds)
            }
            context.startService(intent)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        NotificationHelper.createChannels(this)
        if (_timersMap.value.isEmpty()) {
            val loaded = loadPersistedTimers(this)
            if (loaded.isNotEmpty()) {
                _timersMap.value = loaded
                syncLegacyTimerState()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (_timersMap.value.isEmpty()) {
            val loaded = loadPersistedTimers(this)
            if (loaded.isNotEmpty()) {
                _timersMap.value = loaded
                syncLegacyTimerState()
            }
        }

        val nowMs = System.currentTimeMillis()
        when (intent?.action) {
            ACTION_START -> {
                val ticketId = intent.getLongExtra(EXTRA_TICKET_ID, -1L)
                val ticketNumber = intent.getStringExtra(EXTRA_TICKET_NUMBER) ?: ""
                val clientName = intent.getStringExtra(EXTRA_CLIENT_NAME) ?: ""
                val initialSeconds = intent.getLongExtra(EXTRA_INITIAL_SECONDS, 0L)

                if (ticketId != -1L) {
                    val updatedMap = recalculateMap(_timersMap.value, nowMs).toMutableMap()
                    val existing = updatedMap[ticketId]
                    if (existing != null && existing.isRunning && existing.startedAtWallMs > 0L) {
                        updatedMap[ticketId] = existing.copy(
                            ticketNumber = ticketNumber.ifBlank { existing.ticketNumber },
                            clientName = clientName.ifBlank { existing.clientName }
                        )
                    } else {
                        val baseToUse = if (existing != null && existing.seconds > 0L) existing.seconds else initialSeconds
                        updatedMap[ticketId] = ActiveTimerState(
                            ticketId = ticketId,
                            ticketNumber = ticketNumber,
                            clientName = clientName,
                            seconds = baseToUse,
                            isRunning = true,
                            baseSeconds = baseToUse,
                            startedAtWallMs = nowMs
                        )
                    }
                    _timersMap.value = updatedMap
                    syncLegacyTimerState()
                    persistTimers(this, updatedMap)
                    ensureWakeLock(true)
                    startForeground(NOTIFICATION_ID, buildNotification())
                    startTicking()
                }
            }
            ACTION_PAUSE -> {
                val ticketId = intent.getLongExtra(EXTRA_TICKET_ID, -1L)
                val updatedMap = recalculateMap(_timersMap.value, nowMs).toMutableMap()
                if (ticketId != -1L) {
                    updatedMap[ticketId]?.let {
                        updatedMap[ticketId] = it.copy(
                            isRunning = false,
                            baseSeconds = it.seconds,
                            startedAtWallMs = 0L
                        )
                    }
                } else {
                    updatedMap.forEach { (id, state) ->
                        updatedMap[id] = state.copy(
                            isRunning = false,
                            baseSeconds = state.seconds,
                            startedAtWallMs = 0L
                        )
                    }
                }
                _timersMap.value = updatedMap
                syncLegacyTimerState()
                persistTimers(this, updatedMap)
                val anyRunning = updatedMap.values.any { it.isRunning }
                if (!anyRunning) {
                    timerJob?.cancel()
                    ensureWakeLock(false)
                }
                updateNotification()
            }
            ACTION_STOP -> {
                val ticketId = intent.getLongExtra(EXTRA_TICKET_ID, -1L)
                val updatedMap = recalculateMap(_timersMap.value, nowMs).toMutableMap()
                if (ticketId != -1L) {
                    updatedMap.remove(ticketId)
                } else {
                    updatedMap.clear()
                }
                _timersMap.value = updatedMap
                syncLegacyTimerState()
                persistTimers(this, updatedMap)
                val anyRunning = updatedMap.values.any { it.isRunning }
                if (!anyRunning) {
                    timerJob?.cancel()
                    ensureWakeLock(false)
                }
                if (updatedMap.isEmpty()) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                } else {
                    updateNotification()
                }
            }
            ACTION_UPDATE_SECONDS -> {
                val ticketId = intent.getLongExtra(EXTRA_TICKET_ID, -1L)
                val newSeconds = intent.getLongExtra(EXTRA_INITIAL_SECONDS, 0L)
                if (ticketId != -1L && _timersMap.value.containsKey(ticketId)) {
                    val updatedMap = recalculateMap(_timersMap.value, nowMs).toMutableMap()
                    updatedMap[ticketId]?.let {
                        updatedMap[ticketId] = it.copy(
                            seconds = newSeconds,
                            baseSeconds = newSeconds,
                            startedAtWallMs = if (it.isRunning) nowMs else 0L
                        )
                    }
                    _timersMap.value = updatedMap
                    syncLegacyTimerState()
                    persistTimers(this, updatedMap)
                    updateNotification()
                }
            }
            ACTION_RESTORE, null -> {
                val recalculated = recalculateMap(_timersMap.value, nowMs)
                _timersMap.value = recalculated
                syncLegacyTimerState()
                val anyRunning = recalculated.values.any { it.isRunning }
                if (anyRunning) {
                    ensureWakeLock(true)
                    startForeground(NOTIFICATION_ID, buildNotification())
                    startTicking()
                } else if (recalculated.isEmpty()) {
                    ensureWakeLock(false)
                    stopSelf()
                }
            }
        }
        return START_STICKY
    }

    private fun ensureWakeLock(acquire: Boolean) {
        try {
            if (acquire) {
                if (wakeLock == null) {
                    val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                    wakeLock = pm.newWakeLock(
                        PowerManager.PARTIAL_WAKE_LOCK,
                        "BelottoTech::TimerServiceWakeLock"
                    ).apply {
                        setReferenceCounted(false)
                    }
                }
                if (wakeLock?.isHeld == false) {
                    wakeLock?.acquire(12 * 60 * 60 * 1000L)
                }
            } else {
                if (wakeLock?.isHeld == true) {
                    wakeLock?.release()
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun startTicking() {
        if (timerJob?.isActive == true) return
        timerJob = serviceScope.launch {
            var tickCount = 0L
            while (isActive) {
                delay(1000L)
                val nowMs = System.currentTimeMillis()
                val currentMap = _timersMap.value
                val hasRunning = currentMap.values.any { it.isRunning }
                if (hasRunning) {
                    val updatedMap = recalculateMap(currentMap, nowMs)
                    _timersMap.value = updatedMap
                    syncLegacyTimerState()
                    tickCount++
                    if (tickCount % 5 == 0L) {
                        updateNotification()
                    }
                    if (tickCount % 15 == 0L) {
                        persistTimers(this@TimerService, updatedMap)
                    }
                } else {
                    ensureWakeLock(false)
                    break
                }
            }
        }
    }

    private fun buildNotification(): Notification {
        val runningTimers = _timersMap.value.values.filter { it.isRunning }
        val title: String
        val content: String

        fun fmt(sec: Long): String {
            val h = sec / 3600
            val m = (sec % 3600) / 60
            val s = sec % 60
            return String.format("%02d:%02d:%02d", h, m, s)
        }

        if (runningTimers.isEmpty()) {
            val first = _timersMap.value.values.firstOrNull()
            title = if (first != null) "Atendimento Pausado: ${first.ticketNumber}" else "Cronômetro Belotto Tech"
            content = if (first != null) "${first.clientName} • ${fmt(first.seconds)}" else "Nenhum chamado ativo"
        } else if (runningTimers.size == 1) {
            val single = runningTimers.first()
            title = "Atendimento em Andamento: ${single.ticketNumber}"
            content = "${single.clientName} • ${fmt(single.seconds)}"
        } else {
            title = "${runningTimers.size} Atendimentos em Andamento"
            content = runningTimers.joinToString(" • ") { "${it.ticketNumber}: ${fmt(it.seconds)}" }
        }

        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
        )

        val builder = NotificationCompat.Builder(this, NotificationHelper.CHANNEL_ID_TIMER)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(title)
            .setContentText(content)
            .setOngoing(runningTimers.isNotEmpty())
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(pendingIntent)

        if (runningTimers.size == 1) {
            val single = runningTimers.first()
            builder.setUsesChronometer(true)
            builder.setWhen(System.currentTimeMillis() - (single.seconds * 1000L))
        } else {
            builder.setUsesChronometer(false)
        }

        return builder.build()
    }

    private fun updateNotification() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification())
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val recalculated = recalculateMap(_timersMap.value)
        _timersMap.value = recalculated
        persistTimers(this, recalculated)
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        val recalculated = recalculateMap(_timersMap.value)
        persistTimers(this, recalculated)
        ensureWakeLock(false)
        serviceScope.cancel()
        super.onDestroy()
    }
}
