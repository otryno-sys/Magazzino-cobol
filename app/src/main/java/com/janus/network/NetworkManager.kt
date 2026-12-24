package com.janus.network

import com.janus.model.NetworkNode
import com.janus.storage.JanusDatabase

/**
 * J-NET — Network Manager (preparation for future distributed multi-node collaboration).
 */
class NetworkManager(private val db: JanusDatabase) {
    fun listNodes(): List<NetworkNode> = db.getNodes()
    fun distributedStatus(): String = "SINGOLO NODO (multi-nodo predisposto, sync remoto non ancora implementato in 0.1.0)"
}
