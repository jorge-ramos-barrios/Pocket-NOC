package com.pocketnoc.data

import android.content.Context
import com.pocketnoc.model.CheckType
import com.pocketnoc.model.Endpoint
import com.pocketnoc.model.LatencyThresholds
import com.pocketnoc.model.NetworkProfile
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private const val PHASE2_PREFS_NAME = "pocket_noc_prefs"
private const val KEY_WARN_MS = "latency_warn_ms_v1"
private const val KEY_CRIT_MS = "latency_crit_ms_v1"

sealed class BackupImportResult {
    data class FullProfiles(
        val profiles: List<NetworkProfile>,
        val activeProfileId: String,
        val thresholds: LatencyThresholds?
    ) : BackupImportResult()

    data class LegacyEndpoints(
        val endpoints: List<Endpoint>
    ) : BackupImportResult()
}

fun NocStorage.loadLatencyThresholds(context: Context): LatencyThresholds {
    val prefs = context.getSharedPreferences(PHASE2_PREFS_NAME, Context.MODE_PRIVATE)
    val warn = prefs.getLong(KEY_WARN_MS, 150L).coerceAtLeast(10L)
    val crit = prefs.getLong(KEY_CRIT_MS, 500L).coerceAtLeast(warn + 50L)
    return LatencyThresholds(warningMs = warn, criticalMs = crit)
}

fun NocStorage.saveLatencyThresholds(context: Context, thresholds: LatencyThresholds) {
    val warn = thresholds.warningMs.coerceAtLeast(10L)
    val crit = thresholds.criticalMs.coerceAtLeast(warn + 50L)
    val prefs = context.getSharedPreferences(PHASE2_PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit()
        .putLong(KEY_WARN_MS, warn)
        .putLong(KEY_CRIT_MS, crit)
        .apply()
}

fun NocStorage.exportFullBackupJson(
    profiles: List<NetworkProfile>,
    activeProfileId: String,
    thresholds: LatencyThresholds
): String {
    val profilesArray = JSONArray()
    profiles.forEach { profile ->
        val epArray = JSONArray()
        profile.endpoints.forEach { ep ->
            epArray.put(
                JSONObject().apply {
                    put("id", ep.id)
                    put("name", ep.name)
                    put("host", ep.host)
                    put("port", ep.port)
                    put("group", ep.group)
                    put("checkType", ep.checkType.name)
                    put("notes", ep.notes)
                    put("isPaused", ep.isPaused)
                    put("isPinned", ep.isPinned)
                    put("expectedKeyword", ep.expectedKeyword)
                }
            )
        }
        profilesArray.put(
            JSONObject().apply {
                put("id", profile.id)
                put("name", profile.name)
                put("endpoints", epArray)
            }
        )
    }

    val root = JSONObject().apply {
        put("schemaVersion", 3)
        put("activeProfileId", activeProfileId)
        put(
            "thresholds",
            JSONObject().apply {
                put("warningMs", thresholds.warningMs)
                put("criticalMs", thresholds.criticalMs)
            }
        )
        put("profiles", profilesArray)
    }
    return root.toString(2)
}

fun NocStorage.importFullBackupJson(rawJson: String): BackupImportResult? {
    val trimmed = rawJson.trim()
    if (trimmed.isEmpty()) return null

    if (trimmed.startsWith("[")) {
        val legacy = importConfigJson(trimmed) ?: return null
        return BackupImportResult.LegacyEndpoints(legacy)
    }

    return runCatching {
        val root = JSONObject(trimmed)
        val profilesArr = root.getJSONArray("profiles")
        val parsedProfiles = mutableListOf<NetworkProfile>()

        for (i in 0 until profilesArr.length()) {
            val pObj = profilesArr.getJSONObject(i)
            val pId = pObj.optString("id", "").trim().ifEmpty { "profile_" + UUID.randomUUID().toString() }
            val pName = pObj.optString("name", "").trim().ifEmpty { "Profile " + (i + 1) }
            val epArr = pObj.optJSONArray("endpoints") ?: JSONArray()
            val eps = mutableListOf<Endpoint>()

            for (j in 0 until epArr.length()) {
                val eObj = epArr.getJSONObject(j)
                val name = eObj.getString("name").trim()
                val host = eObj.getString("host").trim()
                val port = eObj.getInt("port")
                if (name.isEmpty() || host.isEmpty() || port !in 1..65535) continue
                eps.add(
                    Endpoint(
                        id = eObj.optString("id", "").trim().ifEmpty { UUID.randomUUID().toString() },
                        name = name,
                        host = host,
                        port = port,
                        group = eObj.optString("group", "General").trim().ifEmpty { "General" },
                        checkType = runCatching {
                            CheckType.valueOf(eObj.optString("checkType", "TCP"))
                        }.getOrDefault(CheckType.TCP),
                        notes = eObj.optString("notes", "").trim(),
                        isPaused = eObj.optBoolean("isPaused", false),
                        isPinned = eObj.optBoolean("isPinned", false),
                        expectedKeyword = eObj.optString("expectedKeyword", "").trim()
                    )
                )
            }

            parsedProfiles.add(
                NetworkProfile(
                    id = pId,
                    name = pName,
                    endpoints = eps
                )
            )
        }

        if (parsedProfiles.isEmpty()) return null

        val rawActive = root.optString("activeProfileId", "")
        val resolvedActive = if (parsedProfiles.any { it.id == rawActive }) {
            rawActive
        } else {
            parsedProfiles.first().id
        }

        val thresholdsObj = root.optJSONObject("thresholds")
        val parsedThresholds = thresholdsObj?.let { t ->
            val warn = t.optLong("warningMs", 150L).coerceAtLeast(10L)
            val crit = t.optLong("criticalMs", 500L).coerceAtLeast(warn + 50L)
            LatencyThresholds(warningMs = warn, criticalMs = crit)
        }

        BackupImportResult.FullProfiles(
            profiles = parsedProfiles,
            activeProfileId = resolvedActive,
            thresholds = parsedThresholds
        )
    }.getOrNull()
}
