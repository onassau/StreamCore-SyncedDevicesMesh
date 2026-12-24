package nl.streamcore.mesh

import android.content.Context

/** Release builds contain the LAN adapter only. */
internal fun syncTransports(context: Context): List<SyncTransport> = listOf(LanSyncTransport(context))
