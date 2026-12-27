package com.pocketnoc.data

import android.content.Context
import com.pocketnoc.model.CheckRecord
import com.pocketnoc.model.CheckType
import com.pocketnoc.model.Endpoint
import com.pocketnoc.model.LatencySample
import com.pocketnoc.model.NetworkProfile
import com.pocketnoc.model.ServiceStatus
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private const val PREFS_NAME = "pocket_noc_prefs"
private const val KEY_PROFILES = "profiles_json_v1"
private const val KEY_ACTIVE_PROFILE_ID = "active_profile_id_v1"
private const val KEY_HISTORY_PREFIX = "history_v1_"

fun NocStorage.ensureDefaultProfiles(
    context: Context,
    defaultHomeName: String = "Home / LAN",
    defaultTestsName: String = "Lab / Tests"
): List<NetworkProfile> {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val raw = prefs.getString(KEY_PROFILES, null)
    if (!raw.isNullOrBlank()) {
        val parsed = parseProfiles(raw)
        if (parsed.isNotEmpty()) return parsed
    }

    val defaults = listOf(
        NetworkProfile(id = "profile_home", name = defaultHomeName, endpoints = loadEndpoints()),
        NetworkProfile(id = "profile_tests", name = defaultTestsName, endpoints = emptyList())
    )
    saveProfiles(context, defaults, activeProfileId = defaults.first().id)
    return defaults
}

fun NocStorage.getActiveProfileId(context: Context): String {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    return prefs.getString(KEY_ACTIVE_PROFILE_ID, "profile_home") ?: "profile_home"
}

fun NocStorage.saveProfiles(context: Context, profiles: List<NetworkProfile>, activeProfileId: String) {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val arr = JSONArray()
    profiles.forEach { profile ->
        val epArr = JSONArray()
        profile.endpoints.forEach { ep ->
            val histArr = JSONArray()
            ep.history.takeLast(30).forEach { rec ->
                histArr.put(
                    JSONObject().apply {
                        put("timestamp", rec.timestamp)
                        put("latencyMs", rec.latencyMs ?: JSONObject.NULL)
                        put("status", rec.status.name)
                        put("httpCode", rec.httpCode ?: JSONObject.NULL)
                    }
                )
            }
            epArr.put(
                JSONObject().apply {
                    put("id", ep.id)
                    put("name", ep.name)
                    put("host", ep.host)
                    put("port", ep.port)
                    put("group", ep.group)
                    put("checkType", ep.checkType.name)
                    put("status", ep.status.name)
                    put("latencyMs", ep.latencyMs ?: JSONObject.NULL)
                    put("httpCode", ep.httpCode ?: JSONObject.NULL)
                    put("lastChecked", ep.lastChecked)
                    put("history", histArr)
                    put("notes", ep.notes)
                    put("isPaused", ep.isPaused)
                    put("isPinned", ep.isPinned)
                    put("expectedKeyword", ep.expectedKeyword)
                    put("sslDaysRemaining", ep.sslDaysRemaining ?: JSONObject.NULL)
                    put("keywordMatched", ep.keywordMatched ?: JSONObject.NULL)
                    put("consecutiveFailures", ep.consecutiveFailures)
                    put("parentEndpointId", ep.parentEndpointId ?: JSONObject.NULL)
                }
            )
        }
        arr.put(
            JSONObject().apply {
                put("id", profile.id)
                put("name", profile.name)
                put("endpoints", epArr)
            }
        )
    }
    prefs.edit()
        .putString(KEY_PROFILES, arr.toString())
        .putString(KEY_ACTIVE_PROFILE_ID, activeProfileId)
        .commit()
}

fun NocStorage.appendLatencySample(
    context: Context,
    endpointId: String,
    sample: LatencySample,
    maxSamples: Int = 200
) {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val existing = loadLatencySamples(context, endpointId).toMutableList()
    existing.add(sample)
    val trimmed = if (existing.size > maxSamples) existing.takeLast(maxSamples) else existing

    val arr = JSONArray()
    trimmed.forEach { s ->
        arr.put(
            JSONObject().apply {
                put("ts", s.timestampEpochMs)
                put("lat", s.latencyMs ?: JSONObject.NULL)
                put("status", s.status.name)
                put("code", s.httpCode ?: JSONObject.NULL)
            }
        )
    }
    prefs.edit().putString(KEY_HISTORY_PREFIX + endpointId, arr.toString()).commit()
}

fun NocStorage.loadLatencySamples(context: Context, endpointId: String): List<LatencySample> {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val raw = prefs.getString(KEY_HISTORY_PREFIX + endpointId, null) ?: return emptyList()
    return runCatching {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val lat = if (obj.isNull("lat")) null else obj.optLong("lat")
                val code = if (obj.isNull("code")) null else obj.optInt("code")
                val status = runCatching { ServiceStatus.valueOf(obj.optString("status")) }
                    .getOrDefault(ServiceStatus.UNKNOWN)
                add(
                    LatencySample(
                        timestampEpochMs = obj.optLong("ts"),
                        latencyMs = lat,
                        status = status,
                        httpCode = code
                    )
                )
            }
        }
    }.getOrDefault(emptyList())
}

fun NocStorage.hydrateEndpointsHistory(context: Context, list: List<Endpoint>): List<Endpoint> {
    val legacyById = loadEndpoints().associateBy { it.id }
    val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    return list.map { ep ->
        val samples = loadLatencySamples(context, ep.id).takeLast(30)
        val fromSamples = samples.map { s ->
            CheckRecord(
                timestamp = timeFmt.format(Date(s.timestampEpochMs)),
                latencyMs = s.latencyMs,
                status = s.status,
                httpCode = s.httpCode
            )
        }
        val legacyHistory = legacyById[ep.id]?.history.orEmpty()
        val bestHistory = listOf(fromSamples, ep.history, legacyHistory)
            .maxByOrNull { it.size }
            .orEmpty()
            .takeLast(30)
        ep.copy(history = bestHistory)
    }
}

private fun parseProfiles(raw: String): List<NetworkProfile> {
    return runCatching {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val epArr = obj.optJSONArray("endpoints") ?: JSONArray()
                val eps = buildList {
                    for (j in 0 until epArr.length()) {
                        val e = epArr.getJSONObject(j)
                        val histArr = e.optJSONArray("history")
                        val histList = buildList {
                            if (histArr != null) {
                                for (k in 0 until histArr.length()) {
                                    val h = histArr.getJSONObject(k)
                                    add(
                                        CheckRecord(
                                            timestamp = h.optString("timestamp", "--:--:--"),
                                            latencyMs = if (h.isNull("latencyMs")) null else h.optLong("latencyMs"),
                                            status = runCatching {
                                                ServiceStatus.valueOf(h.optString("status", "UNKNOWN"))
                                            }.getOrDefault(ServiceStatus.UNKNOWN),
                                            httpCode = if (h.isNull("httpCode")) null else h.optInt("httpCode")
                                        )
                                    )
                                }
                            }
                        }
                        add(
                            Endpoint(
                                id = e.optString("id", UUID.randomUUID().toString()),
                                name = e.optString("name", "Node"),
                                host = e.optString("host", ""),
                                port = e.optInt("port", 80),
                                group = e.optString("group", "Default"),
                                checkType = runCatching { CheckType.valueOf(e.optString("checkType", "TCP")) }
                                    .getOrDefault(CheckType.TCP),
                                status = runCatching { ServiceStatus.valueOf(e.optString("status", "UNKNOWN")) }
                                    .getOrDefault(ServiceStatus.UNKNOWN),
                                latencyMs = if (e.isNull("latencyMs")) null else e.optLong("latencyMs"),
                                httpCode = if (e.isNull("httpCode")) null else e.optInt("httpCode"),
                                lastChecked = e.optString("lastChecked", "--"),
                                history = histList,
                                notes = e.optString("notes", ""),
                                isPaused = e.optBoolean("isPaused", false),
                                isPinned = e.optBoolean("isPinned", false),
                                expectedKeyword = e.optString("expectedKeyword", ""),
                                sslDaysRemaining = if (e.has("sslDaysRemaining") && !e.isNull("sslDaysRemaining")) e.optLong("sslDaysRemaining") else null,
                                keywordMatched = if (e.has("keywordMatched") && !e.isNull("keywordMatched")) e.optBoolean("keywordMatched") else null,
                                consecutiveFailures = e.optInt("consecutiveFailures", 0),
                                parentEndpointId = if (e.has("parentEndpointId") && !e.isNull("parentEndpointId")) e.optString("parentEndpointId", "").trim().ifEmpty { null } else null
                            )
                        )
                    }
                }
                add(
                    NetworkProfile(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        name = obj.optString("name", "Profile"),
                        endpoints = eps
                    )
                )
            }
        }
    }.getOrDefault(emptyList())
}
