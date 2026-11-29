package com.etrisad.zenith.util

import android.app.usage.UsageStatsManager
import com.etrisad.zenith.service.SharedMonitoringState

object ScreenUsageHelper {
    data class UsageResult(
        val appUsageMap: Map<String, Long>,
        val hourlyUsageMap: Map<Int, Map<String, Long>>,
        val sessionCounts: Map<String, Int>,
        val lastUsedMap: Map<String, Long> = emptyMap(),
        val totalGlobalUsage: Long = 0L
    )

    @Volatile
    private var lastResult: UsageResult? = null
    @Volatile
    private var lastQueryTime = 0L
    @Volatile
    var cacheDuration = 60000L
        private set

    fun updateCacheDuration(durationMs: Long) {
        cacheDuration = durationMs
    }
    private val refreshLock = Any()

    fun fetchDetailedUsageToday(
        usageStatsManager: UsageStatsManager,
        includeHourly: Boolean = false,
        dayStartHour: Int = 0,
        dayStartMinute: Int = 0
    ): UsageResult {
        val currentTime = System.currentTimeMillis()
        val todayStart = DateTimeUtils.getDayStartTime(currentTime, dayStartHour, dayStartMinute)
        val todayDateStr = DateTimeUtils.getDayStartDateString(currentTime, dayStartHour, dayStartMinute)

        val cached = lastResult
        if (cached != null && currentTime - lastQueryTime < cacheDuration && lastParsedDate == todayDateStr) {
            return cached
        }

        synchronized(refreshLock) {
            val reCached = lastResult
            if (reCached != null && currentTime - lastQueryTime < cacheDuration && lastParsedDate == todayDateStr) {
                return reCached
            }

            val appUsageMap = mutableMapOf<String, Long>()
            val lastUsedMap = mutableMapOf<String, Long>()
            var totalGlobal = 0L

            val aggregatedStats = try {
                usageStatsManager.queryAndAggregateUsageStats(todayStart, currentTime)
            } catch (e: Exception) {
                null
            }

            aggregatedStats?.forEach { (pkg, stats) ->
                if (!SharedMonitoringState.isPrivatePackage(pkg)) {
                    val time = stats.totalTimeInForeground
                    if (time > 0L) {
                        appUsageMap[pkg] = time
                        totalGlobal += time
                    }
                    lastUsedMap[pkg] = stats.lastTimeUsed
                }
            }

            val result = UsageResult(
                appUsageMap = appUsageMap,
                hourlyUsageMap = emptyMap(),
                sessionCounts = emptyMap(),
                lastUsedMap = lastUsedMap,
                totalGlobalUsage = totalGlobal
            )
            lastResult = result
            lastQueryTime = currentTime
            lastParsedDate = todayDateStr
            return result
        }
    }

    private var lastParsedDate: String? = null

    fun fetchAppUsageTodayTillNow(usageStatsManager: UsageStatsManager, dayStartHour: Int = 0, dayStartMinute: Int = 0): Map<String, Long> {
        return fetchDetailedUsageToday(usageStatsManager, dayStartHour = dayStartHour, dayStartMinute = dayStartMinute).appUsageMap
    }

    fun fetchAppUsageSince(
        usageStatsManager: UsageStatsManager,
        startTime: Long
    ): Map<String, Long> {
        val currentTime = System.currentTimeMillis()
        if (startTime >= currentTime) return emptyMap()

        val usageMap = mutableMapOf<String, Long>()
        val aggregatedStats = try {
            usageStatsManager.queryAndAggregateUsageStats(startTime, currentTime)
        } catch (e: Exception) {
            null
        }

        aggregatedStats?.forEach { (pkg, stats) ->
            if (!SharedMonitoringState.isPrivatePackage(pkg)) {
                val time = stats.totalTimeInForeground
                if (time > 0L) {
                    usageMap[pkg] = time
                }
            }
        }

        return usageMap
    }

    fun clearCache() {
        synchronized(refreshLock) {
            lastResult = null
            lastParsedDate = null
        }
    }
}
