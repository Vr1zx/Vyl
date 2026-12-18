package com.vyl.app.core

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Local persistence only. Nothing ever leaves the device except messages you send. */
class Store(context: Context) : SQLiteOpenHelper(context, "vyl.db", null, 2) {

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
        createContacts(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Never drop chat history: migrate table by table.
        if (oldVersion < 2) createContacts(db)
    }

    private fun createContacts(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS contacts (
                number TEXT PRIMARY KEY, name TEXT NOT NULL,
                device_id TEXT, source TEXT NOT NULL DEFAULT 'manual')"""
        )
    }

    // ------------------------------------------------------------------ peers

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

    // --------------------------------------------------------------- messages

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

    // --------------------------------------------------------------- contacts

    fun loadContacts(): List<Contact> {
        val out = mutableListOf<Contact>()
        readableDatabase.query("contacts", null, null, null, null, null, "name COLLATE NOCASE ASC")
            .use { c ->
                while (c.moveToNext()) {
                    out += Contact(
                        number = c.getString(0),
                        name = c.getString(1),
                        deviceId = if (c.isNull(2)) null else c.getString(2),
                        source = c.getString(3),
                    )
                }
            }
        return out
    }

    fun upsertContact(contact: Contact) {
        val v = ContentValues().apply {
            put("number", contact.number)
            put("name", contact.name)
            put("device_id", contact.deviceId)
            put("source", contact.source)
        }
        writableDatabase.insertWithOnConflict("contacts", null, v, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun getContact(number: String): Contact? {
        readableDatabase.query(
            "contacts", null, "number = ?", arrayOf(number), null, null, null,
        ).use { c ->
            return if (c.moveToNext()) {
                Contact(
                    number = c.getString(0),
                    name = c.getString(1),
                    deviceId = if (c.isNull(2)) null else c.getString(2),
                    source = c.getString(3),
                )
            } else {
                null
            }
        }
    }

    /**
     * Keeps an existing device link and manual entries when the address book
     * re-syncs the same number. (No SQL UPSERT: API 26 ships SQLite 3.18.)
     */
    fun upsertDeviceContact(number: String, name: String) {
        val existing = getContact(number)
        when {
            existing == null -> upsertContact(Contact(number, name, null, "device"))
            existing.source == "device" && existing.name != name -> upsertContact(existing.copy(name = name))
        }
    }

    fun deleteContact(number: String) {
        writableDatabase.delete("contacts", "number = ?", arrayOf(number))
    }

    fun setContactDevice(number: String, deviceId: String?) {
        val v = ContentValues().apply { put("device_id", deviceId) }
        writableDatabase.update("contacts", v, "number = ?", arrayOf(number))
    }

    fun contactForDevice(deviceId: String): Contact? {
        readableDatabase.query(
            "contacts", null, "device_id = ?", arrayOf(deviceId), null, null, null,
        ).use { c ->
            return if (c.moveToNext()) {
                Contact(
                    number = c.getString(0),
                    name = c.getString(1),
                    deviceId = if (c.isNull(2)) null else c.getString(2),
                    source = c.getString(3),
                )
            } else {
                null
            }
        }
    }
}
