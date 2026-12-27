package com.pocketnoc.model

import android.content.Context

object NodeDependencies {

    fun wouldCreateCycle(
        endpoints: List<Endpoint>,
        nodeId: String,
        candidateParentId: String?
    ): Boolean {
        if (candidateParentId.isNullOrBlank()) return false
        if (candidateParentId == nodeId) return true
        val byId = endpoints.associateBy { it.id }
        val visited = mutableSetOf(nodeId)
        var currentId: String? = candidateParentId
        while (currentId != null) {
            if (!visited.add(currentId)) return true
            currentId = byId[currentId]?.parentEndpointId
        }
        return false
    }

    fun allowedParents(
        endpoints: List<Endpoint>,
        nodeId: String?
    ): List<Endpoint> {
        if (nodeId == null) return endpoints
        return endpoints.filter { candidate ->
            candidate.id != nodeId && !wouldCreateCycle(endpoints, nodeId, candidate.id)
        }
    }

    fun sanitizeDependencies(endpoints: List<Endpoint>): List<Endpoint> {
        val validIds = endpoints.map { it.id }.toSet()
        val result = mutableListOf<Endpoint>()
        endpoints.forEach { ep ->
            val rawParent = ep.parentEndpointId?.trim()?.takeIf { it.isNotEmpty() && it in validIds && it != ep.id }
            val probeList = result + ep.copy(parentEndpointId = null) + endpoints.drop(result.size + 1)
            val safeParent = if (rawParent != null && !wouldCreateCycle(probeList, ep.id, rawParent)) {
                rawParent
            } else {
                null
            }
            result.add(ep.copy(parentEndpointId = safeParent))
        }
        return result
    }

    fun findRootDownParent(
        endpoint: Endpoint,
        byId: Map<String, Endpoint>
    ): Endpoint? {
        val immediateId = endpoint.parentEndpointId ?: return null
        val immediate = byId[immediateId] ?: return null
        if (immediate.isPaused || immediate.status != ServiceStatus.DOWN) return null

        var root = immediate
        val visited = mutableSetOf(endpoint.id, immediate.id)
        while (true) {
            val nextId = root.parentEndpointId ?: break
            if (!visited.add(nextId)) break
            val next = byId[nextId] ?: break
            if (next.isPaused || next.status != ServiceStatus.DOWN) break
            root = next
        }
        return root
    }

    fun affectedDownCountByParent(endpoints: List<Endpoint>): Map<String, Int> {
        val byId = endpoints.associateBy { it.id }
        val counts = mutableMapOf<String, Int>()
        endpoints.forEach { ep ->
            if (!ep.isPaused && ep.status == ServiceStatus.DOWN) {
                val root = findRootDownParent(ep, byId)
                if (root != null) {
                    counts[root.id] = (counts[root.id] ?: 0) + 1
                }
            }
        }
        return counts
    }

    fun descendantIds(endpoints: List<Endpoint>, ancestorId: String): Set<String> {
        val childrenByParent = endpoints
            .filter { !it.parentEndpointId.isNullOrBlank() }
            .groupBy { it.parentEndpointId!! }
        val result = mutableSetOf<String>()
        val queue = ArrayDeque<String>()
        queue.add(ancestorId)
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            childrenByParent[current].orEmpty().forEach { child ->
                if (result.add(child.id)) {
                    queue.add(child.id)
                }
            }
        }
        return result
    }

    fun topologicalLevels(endpoints: List<Endpoint>): List<List<Endpoint>> {
        if (endpoints.isEmpty()) return emptyList()
        val byId = endpoints.associateBy { it.id }
        val remaining = endpoints.toMutableList()
        val placed = mutableSetOf<String>()
        val levels = mutableListOf<List<Endpoint>>()

        while (remaining.isNotEmpty()) {
            val ready = remaining.filter { ep ->
                val pId = ep.parentEndpointId
                pId.isNullOrBlank() || pId !in byId || pId in placed
            }
            if (ready.isEmpty()) {
                levels.add(remaining.toList())
                break
            }
            levels.add(ready)
            ready.forEach { placed.add(it.id) }
            remaining.removeAll(ready.toSet())
        }
        return levels
    }
}

object DependencySuppressionStore {
    private const val PREFS = "pocket_noc_dep_suppression"
    private const val KEY_IDS = "suppressed_ids"

    @Synchronized
    fun getAll(context: Context): Set<String> {
        return context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(KEY_IDS, emptySet())
            ?.toSet()
            ?: emptySet()
    }

    @Synchronized
    fun setAll(context: Context, ids: Set<String>) {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY_IDS, ids.toSet())
            .apply()
    }

    @Synchronized
    fun markSuppressed(context: Context, endpointId: String) {
        val current = getAll(context).toMutableSet()
        if (current.add(endpointId)) {
            setAll(context, current)
        }
    }

    @Synchronized
    fun clear(context: Context, endpointId: String): Boolean {
        val current = getAll(context).toMutableSet()
        val removed = current.remove(endpointId)
        if (removed) {
            setAll(context, current)
        }
        return removed
    }
}
