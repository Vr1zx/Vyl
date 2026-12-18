package com.vyl.app.core

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Local persistence only. Nothing ever leaves the device except messages you send. */
class Store(context: Context) : SQLiteOpenHelper(context, "vyl.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE peers (
                id TEXT PRIMARY KEY, name TEXT NOT NULL, ip TEXT NOT NULL DEFAULT '',
                voice_port INTEGER NOT NULL DEFAULT 47476,
                last_seen INTEGER NOT NULL DEFAULT 0,
                transport TEXT NOT NULL DEFAULT 'lan',
                connected INTEGER NOT NULL DEFAULT 0)"""
        )
        db.execSQL(
            """CREATE TABLE messages (
                id TEXT PRIMARY KEY, peer_id TEXT NOT NULL, incoming INTEGER NOT NULL,
                text TEXT NOT NULL, ts INTEGER NOT NULL, status TEXT NOT NULL)"""
        )
        db.execSQL("CREATE INDEX idx_messages_peer_ts ON messages(peer_id, ts)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS messages")
        db.execSQL("DROP TABLE IF EXISTS peers")
        onCreate(db)
    }

    fun loadPeers(): List<Peer> {
        val out = mutableListOf<Peer>()
        readableDatabase.query("peers", null, null, null, null, null, "name COLLATE NOCASE ASC")
            .use { c ->
                while (c.moveToNext()) {
                    out += Peer(
                        id = c.getString(0),
                        name = c.getString(1),
                        ip = c.getString(2),
                        voicePort = c.getInt(3),
                        lastSeenAt = c.getLong(4),
                        transport = c.getString(5),
                        connected = false, // nothing is connected right after a cold start
                    )
                }
            }
        return out
    }

    fun upsertPeer(peer: Peer) {
        val v = ContentValues().apply {
            put("id", peer.id)
            put("name", peer.name)
            put("ip", peer.ip)
            put("voice_port", peer.voicePort)
            put("last_seen", peer.lastSeenAt)
            put("transport", peer.transport)
            put("connected", if (peer.connected) 1 else 0)
        }
        writableDatabase.insertWithOnConflict("peers", null, v, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun loadMessages(): Map<String, List<ChatMessage>> {
        val grouped = mutableMapOf<String, MutableList<ChatMessage>>()
        readableDatabase.query("messages", null, null, null, null, null, "ts ASC").use { c ->
            while (c.moveToNext()) {
                val msg = ChatMessage(
                    id = c.getString(0),
                    peerId = c.getString(1),
                    incoming = c.getInt(2) == 1,
                    text = c.getString(3),
                    ts = c.getLong(4),
                    status = runCatching { MsgStatus.valueOf(c.getString(5)) }
                        .getOrDefault(MsgStatus.SENT),
                )
                grouped.getOrPut(msg.peerId) { mutableListOf() } += msg
            }
        }
        return grouped
    }

    fun insertMessage(msg: ChatMessage) {
        val v = ContentValues().apply {
            put("id", msg.id)
            put("peer_id", msg.peerId)
            put("incoming", if (msg.incoming) 1 else 0)
            put("text", msg.text)
            put("ts", msg.ts)
            put("status", msg.status.name)
        }
        // Idempotent: a retried message keeps its mid, so duplicates are ignored.
        writableDatabase.insertWithOnConflict("messages", null, v, SQLiteDatabase.CONFLICT_IGNORE)
    }

    fun updateMessageStatus(id: String, status: MsgStatus) {
        val v = ContentValues().apply { put("status", status.name) }
        writableDatabase.update("messages", v, "id = ?", arrayOf(id))
    }

    fun failedMessages(peerId: String): List<ChatMessage> =
        loadMessages()[peerId].orEmpty().filter { it.status == MsgStatus.FAILED || it.status == MsgStatus.SENDING }
}
