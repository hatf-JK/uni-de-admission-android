package com.example.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.util.UUID

/**
 * Crash-safe local WAL-mode SQLite database mirroring `uni_admission.sqlite`.
 * Serializes writes cleanly via SQLite WAL + Kotlin synchronized locks.
 * Stores chat sessions, message history (with citations, channel badges, run groups, bookmarks),
 * saved research notes, daily token usage ledger, and tuning config.
 */
class AppDatabase(context: Context) :
    SQLiteOpenHelper(context, "uni_advisor.db", null, 1) {

    private val writeLock = Any()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        try {
            db.enableWriteAheadLogging()
        } catch (_: RuntimeException) {
            // Fallback to default rollback journal if WAL is unavailable on device filesystem
        }
        try {
            db.setForeignKeyConstraintsEnabled(true)
        } catch (_: RuntimeException) {
            // Ignore on unsupported SQLite builds
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS chat_sessions (
                session_id TEXT PRIMARY KEY,
                title TEXT NOT NULL,
                country_code TEXT NOT NULL,
                intake_cycle TEXT NOT NULL,
                tokens_used INTEGER NOT NULL DEFAULT 0,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS chat_messages (
                message_id TEXT PRIMARY KEY,
                session_id TEXT NOT NULL,
                role TEXT NOT NULL,
                content_markdown TEXT NOT NULL,
                provider_id TEXT,
                model_id TEXT,
                prompt_tokens INTEGER NOT NULL DEFAULT 0,
                completion_tokens INTEGER NOT NULL DEFAULT 0,
                citations_json TEXT NOT NULL DEFAULT '[]',
                channel_badges_json TEXT NOT NULL DEFAULT '[]',
                notices_json TEXT NOT NULL DEFAULT '[]',
                run_group_id TEXT,
                run_number INTEGER NOT NULL DEFAULT 1,
                is_bookmarked INTEGER NOT NULL DEFAULT 0,
                feedback INTEGER NOT NULL DEFAULT 0,
                paired_prompt TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL,
                FOREIGN KEY (session_id) REFERENCES chat_sessions(session_id) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS saved_notes (
                note_id TEXT PRIMARY KEY,
                title TEXT NOT NULL,
                content_markdown TEXT NOT NULL,
                tags_json TEXT NOT NULL DEFAULT '[]',
                source_session_id TEXT,
                source_message_id TEXT,
                source_model_label TEXT,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS daily_token_ledger (
                usage_date TEXT NOT NULL,
                provider_id TEXT NOT NULL,
                prompt_tokens INTEGER NOT NULL DEFAULT 0,
                completion_tokens INTEGER NOT NULL DEFAULT 0,
                total_tokens INTEGER NOT NULL DEFAULT 0,
                request_count INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY (usage_date, provider_id)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS app_config (
                key TEXT PRIMARY KEY,
                value TEXT NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Schema v1 — additive migrations will go here in future releases.
    }

    fun getOrCreateSession(
        sessionId: String?,
        countryCode: String,
        intakeCycle: String,
        firstMessagePreview: String,
    ): ChatSessionItem = synchronized(writeLock) {
        val db = writableDatabase
        val sid = sessionId ?: UUID.randomUUID().toString()
        db.rawQuery(
            "SELECT session_id, title, country_code, intake_cycle, tokens_used, updated_at FROM chat_sessions WHERE session_id = ?",
            arrayOf(sid),
        ).use { c ->
            if (c.moveToFirst()) {
                return ChatSessionItem(
                    sessionId = c.getString(0),
                    title = c.getString(1),
                    countryCode = c.getString(2),
                    intakeCycle = c.getString(3),
                    tokensUsed = c.getInt(4),
                    updatedAt = c.getLong(5),
                )
            }
        }
        val clean = firstMessagePreview.trim()
        val title = if (clean.length > 52) clean.take(49) + "…" else clean.ifEmpty { "New Conversation" }
        val now = System.currentTimeMillis()
        db.insertWithOnConflict(
            "chat_sessions",
            null,
            ContentValues().apply {
                put("session_id", sid)
                put("title", title)
                put("country_code", countryCode)
                put("intake_cycle", intakeCycle)
                put("tokens_used", 0)
                put("updated_at", now)
            },
            SQLiteDatabase.CONFLICT_REPLACE,
        )
        ChatSessionItem(sid, title, countryCode, intakeCycle, 0, now)
    }

    fun listSessions(): List<ChatSessionItem> {
        val list = mutableListOf<ChatSessionItem>()
        readableDatabase.rawQuery(
            "SELECT session_id, title, country_code, intake_cycle, tokens_used, updated_at FROM chat_sessions ORDER BY updated_at DESC",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                list += ChatSessionItem(
                    sessionId = c.getString(0),
                    title = c.getString(1),
                    countryCode = c.getString(2),
                    intakeCycle = c.getString(3),
                    tokensUsed = c.getInt(4),
                    updatedAt = c.getLong(5),
                )
            }
        }
        return list
    }

    fun deleteSession(sessionId: String) = synchronized(writeLock) {
        writableDatabase.delete("chat_sessions", "session_id = ?", arrayOf(sessionId))
    }

    fun getMessages(sessionId: String): List<ChatMsg> {
        val list = mutableListOf<ChatMsg>()
        readableDatabase.rawQuery(
            """
            SELECT message_id, session_id, role, content_markdown, provider_id, model_id,
                   prompt_tokens, completion_tokens, citations_json, channel_badges_json, notices_json,
                   run_group_id, run_number, is_bookmarked, feedback, paired_prompt, created_at
            FROM chat_messages WHERE session_id = ? ORDER BY created_at ASC
            """.trimIndent(),
            arrayOf(sessionId),
        ).use { c ->
            while (c.moveToNext()) {
                val pTok = c.getInt(6)
                val cTok = c.getInt(7)
                list += ChatMsg(
                    id = c.getString(0),
                    sessionId = c.getString(1),
                    role = c.getString(2),
                    content = c.getString(3),
                    providerId = c.getString(4),
                    modelId = c.getString(5),
                    tokens = TokenStats(pTok, cTok, pTok + cTok),
                    citations = runCatching { json.decodeFromString<List<CitationItem>>(c.getString(8)) }.getOrDefault(emptyList()),
                    channelBadges = runCatching { json.decodeFromString<List<ChannelBadge>>(c.getString(9)) }.getOrDefault(emptyList()),
                    notices = runCatching { json.decodeFromString<List<GuardrailNotice>>(c.getString(10)) }.getOrDefault(emptyList()),
                    runGroupId = c.getString(11),
                    runNumber = c.getInt(12),
                    isBookmarked = c.getInt(13) != 0,
                    feedback = c.getInt(14),
                    pairedPrompt = c.getString(15),
                    createdAt = c.getLong(16),
                )
            }
        }
        return list
    }

    fun nextRunNumber(runGroupId: String): Int {
        readableDatabase.rawQuery(
            "SELECT MAX(run_number) FROM chat_messages WHERE run_group_id = ? AND role != 'user'",
            arrayOf(runGroupId),
        ).use { c ->
            if (c.moveToFirst() && !c.isNull(0)) return c.getInt(0) + 1
        }
        return 1
    }

    fun insertMessage(msg: ChatMsg) = synchronized(writeLock) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.insertWithOnConflict(
                "chat_messages",
                null,
                ContentValues().apply {
                    put("message_id", msg.id)
                    put("session_id", msg.sessionId)
                    put("role", msg.role)
                    put("content_markdown", msg.content)
                    put("provider_id", msg.providerId)
                    put("model_id", msg.modelId)
                    put("prompt_tokens", msg.tokens.prompt)
                    put("completion_tokens", msg.tokens.completion)
                    put("citations_json", json.encodeToString(msg.citations))
                    put("channel_badges_json", json.encodeToString(msg.channelBadges))
                    put("notices_json", json.encodeToString(msg.notices))
                    put("run_group_id", msg.runGroupId)
                    put("run_number", msg.runNumber)
                    put("is_bookmarked", if (msg.isBookmarked) 1 else 0)
                    put("feedback", msg.feedback)
                    put("paired_prompt", msg.pairedPrompt)
                    put("created_at", msg.createdAt)
                },
                SQLiteDatabase.CONFLICT_REPLACE,
            )
            db.execSQL(
                "UPDATE chat_sessions SET tokens_used = tokens_used + ?, updated_at = ? WHERE session_id = ?",
                arrayOf(msg.tokens.total, System.currentTimeMillis(), msg.sessionId),
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun updateMessageBookmark(messageId: String, bookmarked: Boolean) = synchronized(writeLock) {
        writableDatabase.update(
            "chat_messages",
            ContentValues().apply { put("is_bookmarked", if (bookmarked) 1 else 0) },
            "message_id = ?",
            arrayOf(messageId),
        )
    }

    fun updateMessageFeedback(messageId: String, feedback: Int) = synchronized(writeLock) {
        writableDatabase.update(
            "chat_messages",
            ContentValues().apply { put("feedback", feedback) },
            "message_id = ?",
            arrayOf(messageId),
        )
    }

    fun listBookmarks(): List<BookmarkItem> {
        val list = mutableListOf<BookmarkItem>()
        readableDatabase.rawQuery(
            """
            SELECT m.message_id, m.session_id, s.title, m.content_markdown, m.provider_id, m.model_id,
                   m.run_number, m.citations_json, m.channel_badges_json, m.created_at
            FROM chat_messages m
            INNER JOIN chat_sessions s ON s.session_id = m.session_id
            WHERE m.is_bookmarked = 1
            ORDER BY m.created_at DESC
            """.trimIndent(),
            null,
        ).use { c ->
            while (c.moveToNext()) {
                list += BookmarkItem(
                    messageId = c.getString(0),
                    sessionId = c.getString(1),
                    sessionTitle = c.getString(2),
                    contentMarkdown = c.getString(3),
                    providerId = c.getString(4),
                    modelId = c.getString(5),
                    runNumber = c.getInt(6),
                    citations = runCatching { json.decodeFromString<List<CitationItem>>(c.getString(7)) }.getOrDefault(emptyList()),
                    channelBadges = runCatching { json.decodeFromString<List<ChannelBadge>>(c.getString(8)) }.getOrDefault(emptyList()),
                    createdAt = c.getLong(9),
                )
            }
        }
        return list
    }

    fun insertNote(note: SavedNoteItem) = synchronized(writeLock) {
        writableDatabase.insertWithOnConflict(
            "saved_notes",
            null,
            ContentValues().apply {
                put("note_id", note.noteId)
                put("title", note.title)
                put("content_markdown", note.contentMarkdown)
                put("tags_json", json.encodeToString(note.tags))
                put("source_session_id", note.sourceSessionId)
                put("source_message_id", note.sourceMessageId)
                put("source_model_label", note.sourceModelLabel)
                put("created_at", note.createdAt)
                put("updated_at", note.updatedAt)
            },
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    fun listNotes(query: String = ""): List<SavedNoteItem> {
        val list = mutableListOf<SavedNoteItem>()
        val q = query.trim().lowercase()
        readableDatabase.rawQuery(
            """
            SELECT note_id, title, content_markdown, tags_json, source_session_id, source_message_id,
                   source_model_label, created_at, updated_at
            FROM saved_notes ORDER BY updated_at DESC
            """.trimIndent(),
            null,
        ).use { c ->
            while (c.moveToNext()) {
                val item = SavedNoteItem(
                    noteId = c.getString(0),
                    title = c.getString(1),
                    contentMarkdown = c.getString(2),
                    tags = runCatching { json.decodeFromString<List<String>>(c.getString(3)) }.getOrDefault(emptyList()),
                    sourceSessionId = c.getString(4),
                    sourceMessageId = c.getString(5),
                    sourceModelLabel = c.getString(6),
                    createdAt = c.getLong(7),
                    updatedAt = c.getLong(8),
                )
                if (q.isEmpty() ||
                    item.title.lowercase().contains(q) ||
                    item.contentMarkdown.lowercase().contains(q) ||
                    item.tags.any { it.lowercase().contains(q) }
                ) {
                    list += item
                }
            }
        }
        return list
    }

    fun deleteNote(noteId: String) = synchronized(writeLock) {
        writableDatabase.delete("saved_notes", "note_id = ?", arrayOf(noteId))
    }

    fun getTodayTokensUsed(): Int {
        val today = LocalDate.now().toString()
        readableDatabase.rawQuery(
            "SELECT SUM(total_tokens) FROM daily_token_ledger WHERE usage_date = ?",
            arrayOf(today),
        ).use { c ->
            if (c.moveToFirst() && !c.isNull(0)) return c.getInt(0)
        }
        return 0
    }

    fun recordTokensAtomic(providerId: String, promptTokens: Int, completionTokens: Int) = synchronized(writeLock) {
        val db = writableDatabase
        val today = LocalDate.now().toString()
        val p = promptTokens.coerceAtLeast(0)
        val c = completionTokens.coerceAtLeast(0)
        val tot = p + c
        db.beginTransaction()
        try {
            db.rawQuery(
                "SELECT prompt_tokens, completion_tokens, total_tokens, request_count FROM daily_token_ledger WHERE usage_date = ? AND provider_id = ?",
                arrayOf(today, providerId),
            ).use { cur ->
                if (cur.moveToFirst()) {
                    db.execSQL(
                        "UPDATE daily_token_ledger SET prompt_tokens = ?, completion_tokens = ?, total_tokens = ?, request_count = ? WHERE usage_date = ? AND provider_id = ?",
                        arrayOf(cur.getInt(0) + p, cur.getInt(1) + c, cur.getInt(2) + tot, cur.getInt(3) + 1, today, providerId),
                    )
                } else {
                    db.insert(
                        "daily_token_ledger",
                        null,
                        ContentValues().apply {
                            put("usage_date", today)
                            put("provider_id", providerId)
                            put("prompt_tokens", p)
                            put("completion_tokens", c)
                            put("total_tokens", tot)
                            put("request_count", 1)
                        },
                    )
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun getConfigValue(key: String): String? {
        readableDatabase.rawQuery("SELECT value FROM app_config WHERE key = ?", arrayOf(key)).use { c ->
            if (c.moveToFirst()) return c.getString(0)
        }
        return null
    }

    fun setConfigValue(key: String, value: String) = synchronized(writeLock) {
        writableDatabase.insertWithOnConflict(
            "app_config",
            null,
            ContentValues().apply {
                put("key", key)
                put("value", value)
            },
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }
}
