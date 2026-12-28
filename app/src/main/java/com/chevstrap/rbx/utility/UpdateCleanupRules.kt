package com.chevstrap.rbx.utility

internal object UpdateCleanupRules {
    fun shouldClear(previousUpdateTime: Long, previousVersionCode: Long, targetVersionCode: Long, installedUpdateTime: Long, installedVersionCode: Long): Boolean =
        installedVersionCode == targetVersionCode &&
            (installedVersionCode != previousVersionCode || installedUpdateTime != previousUpdateTime)
}
