package com.chevstrap.rbx.integrations

import chevstrap.extensions.FileTool
import com.chevstrap.rbx.App
import com.chevstrap.rbx.CustomWatcher
import com.chevstrap.rbx.WatcherService
import com.chevstrap.rbx.appDirectories.CommonAppData
import com.chevstrap.rbx.appDirectories.RobloxAccessMode
import com.chevstrap.rbx.appDirectories.RobloxClientData
import com.chevstrap.rbx.enums.ServerType
import com.chevstrap.rbx.models.entities.ActivityData
import com.chevstrap.rbx.ui.NotifyIconWrapper
import com.chevstrap.rbx.integrations.ExperienceSessionBus
import com.chevstrap.rbx.utility.GamesHistoryStore
import com.chevstrap.rbx.utility.PrivilegedShell
import com.chevstrap.rbx.utility.RootShell
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.Date
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.concurrent.Volatile

class ActivityWatcher {

    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    val history: MutableList<ActivityData?> = ArrayList()

    private var discordRPC: RobloxDiscordRPC? = null

    @Volatile
    var isStopMonitoring = false
        private set

    @Volatile
    var isLoopRunning = false
        private set

    @Volatile
    var isInExperience = false

    val isEnableRPC: Boolean
        get() = try {
            App.config.data.showGameActivity
        } catch (_: Exception) {
            false
        }

    @Volatile
    @JvmField
    var data: ActivityData? = null

    private var lastServerOverlayKey: String? = null
    private var idleDisconnectDetected = false
    private var pendingDisconnect: ActivityData? = null
    private var pendingDisconnectAt = 0L

    @Volatile
    private var currentLogName: String? = null

    companion object {
        private const val PROCESS_CHECK_INTERVAL_MS = 3_000L
        private const val PROCESS_GONE_TIMEOUT_MS = 6_000L
        private const val IDLE_POLL_MS = 2_000L
    }

    private fun start() {
        val tag = "ActivityWatcher::start"
        data = ActivityData("")

        val clientData = RobloxClientData()
        val accessMode = try {
            clientData.getAccessMode()
        } catch (_: Exception) {
            RobloxAccessMode.NONE
        }
        App.logger.writeLine(tag, "Roblox access mode: $accessMode")

        val workingPkg = try {
            clientData.findWorkingPackage()
        } catch (_: Exception) {
            null
        }
        App.logger.writeLine(tag, "Working Roblox package: $workingPkg")

        val execPath = workingPkg?.let { clientData.executablePathForPackage(it) } ?: clientData.executablePath
        if (execPath.isNullOrEmpty()) {
            App.logger.writeLine(tag, "Executable path is null or empty")
            App.isLastLogFoundOrMaybeNot = true
            return
        }

        discordRPC = CustomWatcher.getInstance().robloxDiscordRPC

        if (accessMode == RobloxAccessMode.ROOT) {
            startViaRoot(clientData.logDirsForAllPackages())
            return
        }

        if (accessMode == RobloxAccessMode.SHIZUKU) {
            startViaLogcat()
            return
        }

        if (accessMode == RobloxAccessMode.NONE) {
            App.logger.writeLine(tag, "No readable Roblox directory (need Virtual Space or root). Executable path: $execPath")
            App.isLastLogFoundOrMaybeNot = true
            return
        }

        val logLocation = File(execPath, "logs")
        if (!logLocation.exists() && !logLocation.mkdirs()) {
            App.logger.writeLine(
                tag,
                "Failed to create log directory: ${logLocation.absolutePath}"
            )
            App.isLastLogFoundOrMaybeNot = true
            return
        }

        App.logger.writeLine(
            tag,
            "Watching logs from ${logLocation.absolutePath}"
        )
        logFoundLogs(tag, logLocation)

        var randomAccessFile: RandomAccessFile? = null
        var currentLogPath: String? = null
        val logOffsets = mutableMapOf<String, Long>()

        try {
            App.isLastLogFoundOrMaybeNot = true
            var latestLog = getLatestLog(logLocation)

            if (latestLog != null) {
                currentLogPath = latestLog.absolutePath
                currentLogName = latestLog.name
                randomAccessFile = RandomAccessFile(latestLog, "r")
                randomAccessFile.seek(randomAccessFile.length())
                logOffsets[currentLogPath!!] = randomAccessFile.filePointer

                App.logger.writeLine(
                    tag,
                    "Selected log ${latestLog.absolutePath}, starting from EOF (${randomAccessFile.length()} bytes)"
                )
            } else {
                App.logger.writeLine(
                    tag,
                    "No existing Roblox log found. Waiting for a new log..."
                )
            }

            while (!isStopMonitoring) {
                latestLog = getLatestLog(logLocation)

                if (latestLog == null) {
                    Thread.sleep(500)
                    continue
                }

                if (currentLogPath != latestLog.absolutePath) {
                    App.logger.writeLine(
                        tag,
                        "Detected Roblox log change: ${currentLogPath ?: "none"} -> ${latestLog.absolutePath}"
                    )
                    logFoundLogs(tag, logLocation)

                    if (currentLogPath != null && isInExperience) {
                        App.logger.writeLine(
                            tag,
                            "Keeping current session active across Roblox log change"
                        )
                    }

                    currentLogPath?.let { path ->
                        randomAccessFile?.let { file ->
                            logOffsets[path] = file.filePointer
                        }
                    }

                    try {
                        randomAccessFile?.close()
                    } catch (_: IOException) {
                    }

                    try {
                        val newLogFile = RandomAccessFile(latestLog, "r")
                        val savedOffset = logOffsets[latestLog.absolutePath] ?: 0L
                        newLogFile.seek(
                            savedOffset.coerceAtMost(newLogFile.length())
                        )

                        randomAccessFile = newLogFile
                        currentLogPath = latestLog.absolutePath
                        currentLogName = latestLog.name

                        App.logger.writeLine(
                            tag,
                            "Now reading ${latestLog.absolutePath} from offset ${newLogFile.filePointer} of ${newLogFile.length()} bytes"
                        )
                    } catch (e: IOException) {
                        App.logger.writeLine(
                            tag,
                            "Failed to open new Roblox log: ${latestLog.absolutePath}"
                        )
                        App.logger.writeException(tag, e)
                        Thread.sleep(500)
                    }

                    continue
                }

                if (randomAccessFile == null) {
                    try {
                        val newLogFile = RandomAccessFile(latestLog, "r")
                        newLogFile.seek(newLogFile.length())

                        randomAccessFile = newLogFile
                        currentLogPath = latestLog.absolutePath
                        currentLogName = latestLog.name
                        App.logger.writeLine(tag, "Reopened ${latestLog.absolutePath} from EOF (${newLogFile.length()} bytes)")
                    } catch (e: IOException) {
                        App.logger.writeLine(
                            tag,
                            "Failed to reopen Roblox log: ${latestLog.absolutePath}"
                        )
                        App.logger.writeException(tag, e)
                        Thread.sleep(500)
                        continue
                    }
                }

                if (randomAccessFile.length() < randomAccessFile.filePointer) {
                    App.logger.writeLine(
                        tag,
                        "Log file was truncated. Resetting reader."
                    )
                    randomAccessFile.seek(0)
                    currentLogPath?.let { logOffsets[it] = 0L }
                }

                var hasReadData = false

                while (!isStopMonitoring) {
                    val line = randomAccessFile.readLine() ?: break
                    hasReadData = true

                    val decodedLine = try {
                        String(
                            line.toByteArray(Charsets.ISO_8859_1),
                            Charsets.UTF_8
                        )
                    } catch (_: Exception) {
                        line
                    }

                    handleLogEntry(decodedLine)
                }

                currentLogPath?.let { path ->
                    logOffsets[path] = randomAccessFile.filePointer
                }

                if (!hasReadData) {
                    Thread.sleep(500)
                }
            }
        } catch (e: InterruptedException) {
            if (!isStopMonitoring) {
                App.logger.writeLine(
                    tag,
                    "Activity watcher interrupted unexpectedly."
                )
                App.logger.writeException(tag, e)
            } else {
                App.logger.writeLine(
                    tag,
                    "Activity watcher stopped."
                )
            }

            Thread.currentThread().interrupt()
        } catch (e: IOException) {
            App.logger.writeLine(
                tag,
                "Failed to run activity watcher!"
            )
            App.logger.writeException(tag, e)
        } catch (e: Exception) {
            App.logger.writeLine(
                tag,
                "Unexpected error in activity watcher!"
            )
            App.logger.writeException(tag, e)
        } finally {
            App.isLastLogFoundOrMaybeNot = true
            closeRandomAccessFile(randomAccessFile)
        }
    }

    private fun startViaRoot(logDirs: List<String>) {
        val tag = "ActivityWatcher::startViaRoot"

        App.logger.writeLine(tag, "Watching logs via root from $logDirs")
        App.isLastLogFoundOrMaybeNot = true

        var currentRemoteLog: String? = null
        val logOffsets = mutableMapOf<String, Long>()
        var offset = 0L
        var leftover = ""
        var lastProcessCheck = 0L
        var lastSeenAlive = System.currentTimeMillis()

        try {
            val packages = CommonAppData.KNOWN_ROBLOX_PACKAGES
            logFoundRootLogs(tag, logDirs)
            val initial = RootShell.activeLogTarget(packages, logDirs)
            if (initial != null) {
                currentRemoteLog = initial.name.substringAfterLast('/')
                currentLogName = currentRemoteLog
                offset = RootShell.fileLength(initial.readPath).coerceAtLeast(0L)
                logOffsets[currentRemoteLog!!] = offset
                App.logger.writeLine(tag, "Selected log ${initial.name} (${initial.source}, reading via ${initial.readPath}), starting from EOF ($offset bytes)")
            } else {
                App.logger.writeLine(tag, "No existing Roblox log found. Waiting for a new log...")
            }

            while (!isStopMonitoring) {
                val target = RootShell.activeLogTarget(packages, logDirs)
                if (target == null) {
                    if (isInExperience && System.currentTimeMillis() - lastSeenAlive >= PROCESS_GONE_TIMEOUT_MS) {
                        endRobloxSession("Roblox log is no longer available")
                    }
                    Thread.sleep(IDLE_POLL_MS)
                    continue
                }

                val remotePath = target.readPath
                val logName = target.name.substringAfterLast('/')
                val packageName = Regex("""/(com\.roblox[^/]*)/""").find(target.name)?.groupValues?.get(1)
                if (currentRemoteLog != logName) {
                    App.logger.writeLine(tag, "Detected Roblox log change: ${currentRemoteLog ?: "none"} -> ${target.name} (${target.source}, package=${packageName ?: "unknown"}, reading via $remotePath)")
                    logFoundRootLogs(tag, logDirs)
                    if (currentRemoteLog != null && isInExperience) {
                        App.logger.writeLine(
                            tag,
                            "Keeping current session active across Roblox log change"
                        )
                    }

                    currentRemoteLog?.let { logOffsets[it] = offset }

                    currentRemoteLog = logName
                    currentLogName = logName
                    offset = logOffsets[logName] ?: 0L
                    val remoteLength = RootShell.fileLength(remotePath).coerceAtLeast(0L)
                    if (offset > remoteLength) {
                        offset = remoteLength
                    }
                    logOffsets[logName] = offset
                    leftover = ""
                    App.logger.writeLine(tag, "Now reading $logName from offset $offset of $remoteLength bytes")
                }

                val chunk = RootShell.readFromOffset(remotePath, offset)

                if (chunk.isEmpty()) {
                    val now = System.currentTimeMillis()
                    if (!isInExperience) {
                        lastSeenAlive = now
                    } else if (packageName != null && now - lastProcessCheck >= PROCESS_CHECK_INTERVAL_MS) {
                        lastProcessCheck = now
                        if (RootShell.isProcessRunning(packageName)) {
                            lastSeenAlive = now
                        } else if (now - lastSeenAlive >= PROCESS_GONE_TIMEOUT_MS) {
                            endRobloxSession("Roblox process $packageName has not been running for ${PROCESS_GONE_TIMEOUT_MS}ms")
                        }
                    }

                    if (offset > 0) {
                        val len = RootShell.fileLength(remotePath)
                        when {
                            len < 0 -> {
                                App.logger.writeLine(tag, "Log $logName is no longer readable, waiting for the next log")
                                currentRemoteLog = null
                                offset = 0L
                                leftover = ""
                            }
                            len < offset -> {
                                App.logger.writeLine(tag, "Log file was truncated. Resetting reader.")
                                offset = 0L
                                logOffsets[logName] = 0L
                                leftover = ""
                                continue
                            }
                        }
                    }
                    Thread.sleep(if (isInExperience) 500L else IDLE_POLL_MS)
                    continue
                }

                lastSeenAlive = System.currentTimeMillis()
                offset += chunk.size
                logOffsets[logName] = offset

                val text = leftover + String(chunk, Charsets.UTF_8)
                val lines = text.split('\n')
                val endsWithNewline = text.endsWith("\n")
                leftover = if (endsWithNewline) "" else lines.last()
                val complete = if (endsWithNewline) lines else lines.dropLast(1)

                for (raw in complete) {
                    if (isStopMonitoring) break
                    val line = raw.trimEnd('\r')
                    if (line.isNotEmpty()) {
                        handleLogEntry(line)
                    }
                }
            }
        } catch (e: InterruptedException) {
            if (!isStopMonitoring) {
                App.logger.writeLine(tag, "Activity watcher interrupted unexpectedly.")
                App.logger.writeException(tag, e)
            } else {
                App.logger.writeLine(tag, "Activity watcher stopped.")
            }
            Thread.currentThread().interrupt()
        } catch (e: Exception) {
            App.logger.writeLine(tag, "Unexpected error in root activity watcher!")
            App.logger.writeException(tag, e)
        } finally {
            App.isLastLogFoundOrMaybeNot = true
        }
    }

    private fun startViaLogcat() {
        val tag = "ActivityWatcher::startViaLogcat"
        App.isLastLogFoundOrMaybeNot = true
        currentLogName = "logcat"
        App.logger.writeLine(tag, "Roblox data directory is not readable with Shizuku (uid=${PrivilegedShell.uid()}), streaming Roblox logs from logcat instead")

        val pidofCommand = "pidof ${CommonAppData.KNOWN_ROBLOX_PACKAGES.joinToString(" ") { RootShell.esc(it) }} 2>/dev/null"
        val monitor = Thread {
            var lastSeenAlive = System.currentTimeMillis()
            while (!isStopMonitoring) {
                try {
                    Thread.sleep(PROCESS_CHECK_INTERVAL_MS)
                } catch (_: InterruptedException) {
                    break
                }
                val now = System.currentTimeMillis()
                val res = PrivilegedShell.execBytes(pidofCommand, 8_000L)
                if (res == null || !isInExperience || String(res.stdout).isNotBlank()) {
                    lastSeenAlive = now
                } else if (now - lastSeenAlive >= PROCESS_GONE_TIMEOUT_MS) {
                    endRobloxSession("Roblox process has not been running for ${PROCESS_GONE_TIMEOUT_MS}ms")
                    lastSeenAlive = now
                }
            }
        }
        monitor.isDaemon = true
        monitor.start()

        try {
            while (!isStopMonitoring) {
                val started = PrivilegedShell.streamLines("logcat -v raw -T 1 -s Roblox:I", { isStopMonitoring }) { handleLogEntry(it) }
                if (!started) {
                    App.logger.writeLine(tag, "Failed to start logcat through Shizuku, retrying")
                } else if (!isStopMonitoring) {
                    App.logger.writeLine(tag, "logcat stream ended, restarting")
                }
                if (!isStopMonitoring) Thread.sleep(IDLE_POLL_MS)
            }
        } catch (e: InterruptedException) {
            App.logger.writeLine(tag, "Activity watcher stopped.")
            Thread.currentThread().interrupt()
        } catch (e: Exception) {
            App.logger.writeLine(tag, "Unexpected error in logcat activity watcher!")
            App.logger.writeException(tag, e)
        } finally {
            monitor.interrupt()
            App.isLastLogFoundOrMaybeNot = true
        }
    }

    private fun logFoundLogs(tag: String, logLocation: File) {
        try {
            val files = FileTool.listFiles(logLocation).filter { it.isFile }.sortedByDescending { it.lastModified() }
            if (files.isEmpty()) {
                App.logger.writeLine(tag, "Found 0 Roblox log files in ${logLocation.absolutePath}")
                return
            }
            val shown = files.take(10).joinToString("\n") { "  ${it.name} (${it.length()} bytes, modified ${Date(it.lastModified())})" }
            App.logger.writeLine(tag, "Found ${files.size} Roblox log file(s) in ${logLocation.absolutePath}, newest first:\n$shown")
        } catch (e: Exception) {
            App.logger.writeException(tag, e)
        }
    }

    private fun logFoundRootLogs(tag: String, logDirs: List<String>) {
        val files = RootShell.listLogFiles(logDirs)
        if (files.isEmpty()) {
            App.logger.writeLine(tag, "Found 0 Roblox log files in $logDirs")
            return
        }
        App.logger.writeLine(tag, "Found Roblox log file(s) via root, newest first (max 10):\n${files.joinToString("\n") { "  $it" }}")
    }

    private fun getLatestLog(logLocation: File): File? {
        return try {
            FileTool.listFiles(logLocation)
                .filter { it.isFile }
                .maxWithOrNull(
                    compareBy<File> { it.lastModified() }
                        .thenBy { it.length() }
                )
        } catch (e: Exception) {
            App.logger.writeException(
                "ActivityWatcher::getLatestLog",
                e
            )
            null
        }
    }

    private fun closeRandomAccessFile(file: RandomAccessFile?) {
        try {
            file?.close()
        } catch (_: IOException) {
        }
    }

    private fun updateServerType(activityData: ActivityData) {
        val rootPlaceId = activityData.rootPlaceId
        val placeId = activityData.placeId

        activityData.serverType = when {
            rootPlaceId == 0L ||
                    placeId == 0L ||
                    rootPlaceId == placeId -> ServerType.PUBLIC

            else -> ServerType.RESERVED
        }

        App.logger.writeLine(
            "ActivityWatcher::updateServerType",
            "Server type updated: rootPlaceId=$rootPlaceId, " +
                    "placeId=$placeId, serverType=${activityData.serverType}"
        )
    }
    
    @Synchronized
    private fun finishActiveActivity(
        reason: ExperienceSessionBus.EndReason = ExperienceSessionBus.EndReason.UNKNOWN
    ) {
        val activityData = data ?: return

        if (!isInExperience || activityData.placeId == 0L) {
            return
        }

        activityData.timeLeft = Date()
        updateServerType(activityData)
        addToHistory(activityData)
        ExperienceSessionBus.sessionEnded(activityData, reason)

        isInExperience = false
        data = ActivityData("")
        lastServerOverlayKey = null

        App.appContext?.let {
            NotifyIconWrapper.hideConnectionNotification(it)

            if (isEnableRPC) {
                NotifyIconWrapper.hideDiscordRpcVisibilityNotification(it)
            }
        }

        discordRPC?.stopRPC()
    }

    private fun notifyServerConnection(
        activityData: ActivityData,
        address: String
    ) {
        val context = App.appContext ?: return
        val normalizedAddress = address.trim().substringBefore("|").trim()

        if (normalizedAddress.isEmpty()) {
            return
        }

        activityData.machineAddress = normalizedAddress

        if (!App.config.data.serverLocationIndicatorEnabled) {
            return
        }

        val key = "${activityData.placeId}:$normalizedAddress"
        if (key == lastServerOverlayKey) {
            return
        }

        lastServerOverlayKey = key

        NotifyIconWrapper.showConnectionNotification(
            context,
            activityData,
            normalizedAddress,
            activityData.universeId.toString()
        )
    }

    private fun addToHistory(activityData: ActivityData) {
        val previous = history.lastOrNull()

        if (
            previous != null &&
            previous.universeId == activityData.universeId &&
            (
                    previous.serverType == ServerType.RESERVED ||
                            activityData.serverType == ServerType.RESERVED
                    )
        ) {
            previous.timeJoined = listOfNotNull(
                previous.timeJoined,
                activityData.timeJoined
            ).minOrNull()

            previous.timeLeft = listOfNotNull(
                previous.timeLeft,
                activityData.timeLeft
            ).maxOrNull()

            GamesHistoryStore.remove(activityData)
            GamesHistoryStore.upsert(previous)

            App.logger.writeLine(
                "ActivityWatcher::addToHistory",
                "Merged reserved server into previous game history: " +
                        "universeId=${activityData.universeId}"
            )

            return
        }

        history.add(activityData)
        GamesHistoryStore.upsert(activityData)

        App.logger.writeLine(
            "ActivityWatcher::addToHistory",
            "Added game history: " +
                    "serverType=${activityData.serverType}, " +
                    "rootPlaceId=${activityData.rootPlaceId}, " +
                    "placeId=${activityData.placeId}, " +
                    "universeId=${activityData.universeId}"
        )
    }

    private fun handleLogEntry(line: String) {
        val tag = "ActivityWatcher::handleLogEntry"
        val lowerLine = line.lowercase()
        if ((lowerLine.contains("idle") || lowerLine.contains("idled")) &&
            (lowerLine.contains("disconnect") || lowerLine.contains("kick") || lowerLine.contains("timeout") || lowerLine.contains("error"))) {
            idleDisconnectDetected = true
            val pending = pendingDisconnect
            if (pending != null && System.currentTimeMillis() - pendingDisconnectAt < 30_000L) {
                pendingDisconnect = null
                idleDisconnectDetected = false
                ExperienceSessionBus.sessionEnded(pending, ExperienceSessionBus.EndReason.DISCONNECT)
            }
        }
        val joinServer = "[FLog::Output] ! Joining game"
        val leaveServer = "[FLog::Network] Time to disconnect replication data"
        val connection = "Info [DFLog::NetworkClient] Connection accepted from"
        val leavingRoblox = "[FLog::SingleSurfaceApp] setStage: (stage:None)"
        val universe = "[FLog::GameJoinLoadTime] Report game_join_loadtime:"
        val bsRPC = "[BloxstrapRPC]"

        if (
            !line.contains(joinServer) &&
            !line.contains(leaveServer) &&
            !line.contains(connection) &&
            !line.contains(bsRPC) &&
            !line.contains(leavingRoblox) &&
            !line.contains(universe)
        ) {
            return
        }

        if (!line.contains(bsRPC)) App.logger.writeLine(tag, "[${currentLogName ?: "unknown log"}] $line")

        var activityData = data ?: return

        try {
            if (line.contains(leavingRoblox)) {
                pendingDisconnect = null
                idleDisconnectDetected = false
                endRobloxSession("Roblox closed")
                return
            }

            if (
                isInExperience &&
                activityData.placeId != 0L &&
                line.contains(leaveServer)
            ) {
                if (!idleDisconnectDetected) {
                    pendingDisconnect = activityData
                    pendingDisconnectAt = System.currentTimeMillis()
                }
                finishActiveActivity(if (idleDisconnectDetected) ExperienceSessionBus.EndReason.DISCONNECT else ExperienceSessionBus.EndReason.UNKNOWN)
                idleDisconnectDetected = false
                return
            }

            if (line.contains(joinServer)) {
                idleDisconnectDetected = false
                pendingDisconnect = null
                lastServerOverlayKey = null

                if (isInExperience || activityData.placeId != 0L) {
                    App.logger.writeLine(tag, "Joining a new game while still in placeId=${activityData.placeId}, finishing previous session")
                    finishActiveActivity(ExperienceSessionBus.EndReason.JOINED_ANOTHER)
                    isInExperience = false
                    data = ActivityData("")
                    activityData = data ?: return
                }

                try {
                    val match = Regex(
                        """Joining game '([^']+)' place (\d+) at (.+)"""
                    ).find(line)

                    if (match != null) {
                        val jobId = match.groupValues[1].trim()
                        val placeId = match.groupValues[2]
                            .trim()
                            .toLongOrNull()
                        val serverIP = match.groupValues[3].trim()

                        if (jobId.isNotEmpty() && placeId != null) {
                            App.logger.writeLine(
                                tag,
                                "Joining game: placeId=$placeId, " +
                                        "jobId=$jobId, serverIP=$serverIP"
                            )

                            isInExperience = true
                            activityData.timeJoined = Date()
                            activityData.placeId = placeId
                            activityData.jobId = jobId

                            updateServerType(activityData)
                            GamesHistoryStore.upsert(activityData)
                            ExperienceSessionBus.sessionStarted(activityData)
                            discordRPC?.resumeRPC()

                            if (serverIP.isNotBlank()) {
                                notifyServerConnection(activityData, serverIP)
                            }
                        } else {
                            App.logger.writeLine(
                                tag,
                                "Failed to parse join experience info or game info: $line"
                            )
                        }
                    } else {
                        App.logger.writeLine(
                            tag,
                            "Failed to parse join experience info or game info: $line"
                        )
                    }
                } catch (e: Exception) {
                    App.logger.writeLine(
                        tag,
                        "Failed to parse join experience info or game info"
                    )
                    App.logger.writeException(tag, e)
                }

                return
            }

            if (
                isInExperience &&
                activityData.placeId != 0L &&
                line.contains(connection)
            ) {
                try {
                    val match = Regex(
                        """Connection accepted from\s+(.+)$"""
                    ).find(line)

                    if (match != null) {
                        val location = match.groupValues[1]
                            .trim()
                            .substringBefore("|")
                            .trim()

                        if (location.isNotEmpty()) {
                            App.logger.writeLine(
                                tag,
                                "Connection string: $line"
                            )

                            activityData.machineAddress = location

                            if (activityData.universeId.toULong() == 0UL) {
                                App.logger.writeLine(
                                    tag,
                                    "Connection accepted before universe ID was parsed"
                                )
                                App.logger.writeLine(
                                    tag,
                                    "Machine address: ${activityData.machineAddress}"
                                )
                            }

                            notifyServerConnection(activityData, location)

                            if (isEnableRPC) {
                                App.appContext?.let {
                                    NotifyIconWrapper.showDiscordRpcVisibilityNotification(
                                        it,
                                        discordRPC?.isVisibleState() == true
                                    )
                                }
                            }
                        } else {
                            App.logger.writeLine(
                                tag,
                                "Unexpected connection format: $line"
                            )
                        }
                    } else {
                        App.logger.writeLine(
                            tag,
                            "Unexpected connection format: $line"
                        )
                    }
                } catch (e: Exception) {
                    App.logger.writeLine(
                        tag,
                        "Failed to parse connection string"
                    )
                    App.logger.writeException(tag, e)
                }

                return
            }

            if (
                isInExperience &&
                activityData.placeId != 0L &&
                line.contains(universe)
            ) {
                try {
                    val userIndex = line.indexOf("userid:")

                    if (userIndex != -1) {
                        val userStart = userIndex + "userid:".length
                        val userEnd = line.indexOf(",", userStart)
                            .takeIf { it != -1 }
                            ?: line.length

                        line.substring(userStart, userEnd)
                            .trim()
                            .toLongOrNull()
                            ?.let {
                                activityData.userId = it
                            }
                    }

                    val universeIndex = line.indexOf("universeid:")

                    if (universeIndex != -1) {
                        val universeStart =
                            universeIndex + "universeid:".length

                        val universeEnd = line.indexOf(
                            ",",
                            universeStart
                        ).takeIf { it != -1 } ?: line.length

                        line.substring(
                            universeStart,
                            universeEnd
                        )
                            .trim()
                            .toLongOrNull()
                            ?.let { universeId ->
                                activityData.setUniverseId(universeId) { success ->
                                    // Ignore callbacks belonging to an older game session.
                                    if (
                                        success &&
                                        isInExperience &&
                                        data === activityData
                                    ) {
                                        updateServerType(activityData)
                                        GamesHistoryStore.upsert(activityData)
                                        runCatching { com.chevstrap.rbx.utility.PrivateServerStore.recordUniverse(activityData) }

                                        if (isEnableRPC) {
                                            discordRPC?.setCurrentGame()
                                        }
                                    }
                                }
                            }
                    }
                } catch (e: Exception) {
                    App.logger.writeLine(
                        tag,
                        "Failed to parse user/universe id info"
                    )
                    App.logger.writeException(tag, e)
                }

                return
            }

            if (line.contains(bsRPC)) {
                App.logger.writeLine(tag, "BloxstrapRPC line (inExperience=$isInExperience, enableRPC=$isEnableRPC, allowCustom=${App.config.data.discordAllowCustomPresence}): $line")
                if (!isInExperience || !App.config.data.discordAllowCustomPresence) {
                    return
                }

                val jsonStart = line.indexOf(
                    "{",
                    line.indexOf(bsRPC)
                )

                if (jsonStart == -1) {
                    App.logger.writeLine(
                        tag,
                        "Failed to assert format for RPC message entry"
                    )
                    App.logger.writeLine(tag, line)
                    return
                }

                val messagePlain = line.substring(jsonStart).trim()

                App.logger.writeLine(
                    tag,
                    "Received message: '$messagePlain'"
                )

                try {
                    if (isEnableRPC) {
                        discordRPC?.processRPCMessage(
                            JSONObject(messagePlain)
                        )
                    }
                } catch (e: Exception) {
                    App.logger.writeLine(
                        tag,
                        "Failed to parse message! " +
                                "(JSON deserialization threw an exception)"
                    )
                    App.logger.writeException(tag, e)
                }
            }
        } catch (e: Exception) {
            App.logger.writeLine(
                tag,
                "Failed to handle log entry"
            )
            App.logger.writeException(tag, e)
        }
    }

    private fun endRobloxSession(reason: String) {
        App.logger.writeLine("ActivityWatcher::endRobloxSession", "$reason. Waiting for Roblox to start again.")

        finishActiveActivity(ExperienceSessionBus.EndReason.ROBLOX_CLOSED)
        isInExperience = false
        data = ActivityData("")

        App.appContext?.let {
            NotifyIconWrapper.hideDiscordRpcVisibilityNotification(it)
        }

        discordRPC?.stopRPC()
    }

    internal fun isInExperienceState(): Boolean = isInExperience

    internal fun getActivityData(): ActivityData? = data

    fun dispose() {
        val tag = "ActivityWatcher::dispose"

        if (isStopMonitoring) {
            return
        }

        finishActiveActivity(ExperienceSessionBus.EndReason.DISPOSED)
        isStopMonitoring = true

        App.logger.writeLine(
            tag,
            "Disposing activity watcher session"
        )

        try {
            discordRPC?.dispose()
        } catch (e: Exception) {
            App.logger.writeLine(
                tag,
                "Failed to dispose Discord RPC."
            )
            App.logger.writeException(tag, e)
        }

        App.appContext?.let {
            NotifyIconWrapper.hideConnectionNotification(it)

            if (isEnableRPC) {
                NotifyIconWrapper.hideDiscordRpcVisibilityNotification(it)
            }
        }

        if (!executor.isShutdown) {
            executor.shutdownNow()
        }
    }

    fun runWatcher() {
        val tag = "ActivityWatcher::runWatcher"

        if (isStopMonitoring) {
            App.logger.writeLine(
                tag,
                "Cannot start activity watcher because it has been disposed."
            )
            return
        }

        if (executor.isShutdown) {
            App.logger.writeLine(
                tag,
                "Cannot start activity watcher because executor is shut down."
            )
            return
        }

        App.logger.writeLine(
            tag,
            "Starting activity watcher session"
        )

        try {
            isLoopRunning = true
            WatcherService.start(App.appContext)

            executor.submit {
                try {
                    start()
                } finally {
                    isLoopRunning = false
                    App.logger.writeLine(tag, "Activity watcher loop ended")
                }
            }
        } catch (e: Exception) {
            isLoopRunning = false
            App.logger.writeLine(
                tag,
                "Failed to submit activity watcher task."
            )
            App.logger.writeException(tag, e)
        }
    }
}
